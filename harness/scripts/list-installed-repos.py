#!/usr/bin/env python3
"""
GitHub App이 설치된 모든 레포를 installation 단위로 조회해서
GitHub Actions matrix용 JSON을 stdout으로 출력합니다.

출력 형식:
  [{"id": 12345, "config": "group:\n  - repos: |..."}, ...]

DataGSM 프로젝트에 등록된 레포와 허용 소유자(ALLOWED_OWNERS)의 레포만 동기화합니다.
App만 설치하고 등록하지 않은 레포는 sync.yml도 읽지 않고 건너뜁니다.

각 레포 루트의 .harness/sync.yml을 읽어 동기화할 항목을 결정합니다.
파일이 없으면 sync-manifest.yml의 defaults 그룹을 모두 적용합니다. 조회 오류나
파싱 오류가 발생한 레포는 이번 실행에서 건너뜁니다.

.harness/sync.yml 형식:
  enabled:       # 이 레포의 동기화 여부 (기본값: true)
    false        # false면 매트릭스에서 제외되어 아무 작업도 하지 않는다
  groups:        # 포함할 그룹 (기본값: defaults 그룹 전체)
    - claude
    - codex
  exclude:       # groups에서 제외할 항목 ID
    - claude/skills/kotest-guide
  include:       # groups 외에 추가할 항목 ID
    - claude/hooks/ktlint
  overrides:     # 항목별 true/false 또는 버전 문자열("v1") 지정
    claude/skills/git-commit: false
  pr_label:      # sync PR에 'harness sync:하네스 동기화' 라벨을 붙일지 (기본값: true)
    false

환경변수:
  APP_ID           - GitHub App ID
  APP_PRIVATE_KEY  - GitHub App Private Key (.pem 전체 내용)
  SOURCE_PREFIX    - 동기화 액션이 원본 파일을 찾을 때 manifest src 앞에 붙일 경로 (예: harness/)
  TARGET_REPO      - 이 레포만 동기화 (owner/repository, 선택)
  SYNC_TARGETS_URL   - DataGSM 웹의 동기화 대상 목록 API 주소 (/v1/harness/sync-targets)
  SYNC_TARGETS_TOKEN - 위 API의 공유 토큰
  ALLOWED_OWNERS     - 등록 없이 동기화할 소유자, 쉼표 구분 (기본값: themoment-team)

원본 레포도 App이 설치되고 허용 대상이면 다른 레포와 같이 동기화 대상에 포함됩니다.
"""
from __future__ import annotations

import base64
import io
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import defaultdict
from pathlib import Path

import yaml


MANIFEST_PATH = Path(__file__).parent.parent / "sync-manifest.yml"
GH_API_BASE = "https://api.github.com"

# sync PR에 기본으로 붙는 라벨. .harness/sync.yml의 pr_label: false 로 비활성화 가능.
SYNC_PR_LABEL = "harness sync:하네스 동기화"

SYNC_TOKEN_HEADER = "X-Harness-Sync-Token"
DEFAULT_ALLOWED_OWNERS = "themoment-team"


def load_manifest() -> dict:
    with open(MANIFEST_PATH) as f:
        return yaml.safe_load(f)


def generate_jwt(app_id: str, private_key: str) -> str:
    import jwt

    now = int(time.time())
    payload = {"iat": now - 60, "exp": now + 600, "iss": app_id}
    return jwt.encode(payload, private_key, algorithm="RS256")


def app_api(endpoint: str, app_jwt: str, method: str = "GET") -> any:
    """App JWT 인증이 필요한 엔드포인트 호출 (Bearer 스킴 사용)."""
    results = []
    url = f"{GH_API_BASE}{endpoint}"
    while url:
        req = urllib.request.Request(
            url,
            data=b"" if method == "POST" else None,
            method=method,
            headers={
                "Authorization": f"Bearer {app_jwt}",
                "Accept": "application/vnd.github+json",
                "X-GitHub-Api-Version": "2022-11-28",
            },
        )
        with urllib.request.urlopen(req) as resp:
            data = json.loads(resp.read())
            link_header = resp.headers.get("Link", "")
            if isinstance(data, list):
                results.extend(data)
            else:
                return data
            next_url = None
            for part in link_header.split(","):
                if 'rel="next"' in part:
                    next_url = part.strip().split(";")[0].strip().strip("<>")
                    break
            url = next_url
    return results


def get_installation_token(inst_id: int, app_jwt: str) -> str:
    data = app_api(f"/app/installations/{inst_id}/access_tokens", app_jwt, method="POST")
    return data["token"]


def gh_api(endpoint: str, token: str) -> any:
    """Installation token 인증이 필요한 엔드포인트 호출 (gh CLI 사용)."""
    result = subprocess.run(
        ["gh", "api", endpoint, "--paginate", "--slurp"],
        env={**os.environ, "GH_TOKEN": token},
        capture_output=True,
        text=True,
        check=True,
    )
    pages = json.loads(result.stdout)
    if not pages:
        return []
    if isinstance(pages[0], list):
        return [item for page in pages for item in page]
    data = pages[0]
    if "repositories" in data:
        data["repositories"] = [repo for page in pages for repo in page["repositories"]]
    return data


class SyncTargetsError(Exception):
    """DataGSM 동기화 대상 목록을 받지 못함. 빈 목록으로 진행하면 모든 레포를 건너뛰므로 실행 전체를 멈춘다."""


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    # urllib은 리다이렉트할 때 요청 헤더를 그대로 복사하므로 토큰이 다른 호스트로 넘어가지 않게 3xx를 오류로 올린다
    def redirect_request(self, *args, **kwargs):
        return None


_SYNC_TARGETS_OPENER = urllib.request.build_opener(_NoRedirect)


def fetch_sync_targets(url: str, token: str) -> set[str]:
    """DataGSM 프로젝트에 등록된 레포를 소문자 owner/repo 집합으로 돌려준다."""
    if urllib.parse.urlsplit(url).scheme != "https":
        raise SyncTargetsError("동기화 대상 목록 주소는 https여야 합니다")
    req = urllib.request.Request(
        url,
        headers={SYNC_TOKEN_HEADER: token, "Accept": "application/json"},
    )
    try:
        with _SYNC_TARGETS_OPENER.open(req, timeout=30) as resp:
            body = json.loads(resp.read())
    except urllib.error.HTTPError as e:
        raise SyncTargetsError(f"동기화 대상 목록 조회 실패 (HTTP {e.code})") from e
    except (urllib.error.URLError, TimeoutError, ValueError) as e:
        raise SyncTargetsError(f"동기화 대상 목록 조회 실패 ({type(e).__name__})") from e

    repositories = (body.get("data") or {}).get("repositories") if isinstance(body, dict) else None
    if not isinstance(repositories, list) or not all(isinstance(r, str) for r in repositories):
        raise SyncTargetsError("동기화 대상 목록 응답 형식이 올바르지 않습니다")
    return {r.lower() for r in repositories}


def parse_allowed_owners(raw: str | None) -> set[str]:
    return {owner.strip().lower() for owner in (raw or DEFAULT_ALLOWED_OWNERS).split(",") if owner.strip()}


def is_allowed(full_name: str, allowed_owners: set[str], registered: set[str]) -> bool:
    # GitHub은 owner/repo 이름의 대소문자를 구분하지 않는다
    name = full_name.lower()
    return name.split("/", 1)[0] in allowed_owners or name in registered


class ConfigFetchError(Exception):
    """레포별 sync.yml 조회 또는 파싱 실패."""


def get_repo_harness_config(full_name: str, token: str) -> dict | None:
    result = subprocess.run(
        ["gh", "api", f"/repos/{full_name}/contents/.harness/sync.yml"],
        env={**os.environ, "GH_TOKEN": token},
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        # gh 상태 줄(`gh: <message> (HTTP <status>)`)로만 판정해 부가 메시지 속 404 문자열에 속지 않는다
        lines = result.stderr.splitlines()
        status_line = next((line for line in lines if line.startswith("gh: ")), "")
        if status_line.endswith("(HTTP 404)"):
            return None
        detail = " / ".join(lines[:3]) or "알 수 없는 오류"
        raise ConfigFetchError(f"{full_name}: gh api 실패(exit {result.returncode}): {detail}")
    try:
        data = json.loads(result.stdout)
        content = base64.b64decode(data["content"]).decode()
    except (ValueError, KeyError, TypeError, UnicodeDecodeError) as e:
        raise ConfigFetchError(f"{full_name}: sync.yml 응답 파싱 실패 ({type(e).__name__})") from e
    try:
        config = yaml.safe_load(content)
    except yaml.YAMLError as e:
        raise ConfigFetchError(f"{full_name}: sync.yml YAML 파싱 실패 ({type(e).__name__})") from e
    if config is None:
        return {}
    if not isinstance(config, dict):
        raise ConfigFetchError(f"{full_name}: sync.yml 루트는 mapping이어야 합니다")
    # 키만 있고 값이 없으면(null) 웹 화면과 같이 키가 없는 것으로 보고 기본값을 쓴다
    return {key: value for key, value in config.items() if value is not None}


# 이 값들은 워크플로 셸 명령, 액션 설정 YAML, GitHub API 경로에 들어간다.
# 설치 레포의 쓰기 권한만으로 바꿀 수 있는 값이므로 git 브랜치 규칙의 안전한 부분집합만 받는다
SAFE_BRANCH_PATTERN = re.compile(r"^(?![-./])(?!.*//)(?!.*\.\.)(?!.*/\.)(?!.*[/.]$)(?!.*\.lock$)[A-Za-z0-9._/-]+$")
SAFE_BRANCH_PREFIX_PATTERN = re.compile(r"^(?![-./])(?!.*//)(?!.*\.\.)(?!.*/\.)[A-Za-z0-9._/-]+$")


def resolve_branch_settings(full_name: str, config: dict | None, default_branch: str) -> tuple[str, str]:
    """sync.yml의 branch_prefix·base_branch를 기본값과 합쳐 검증한 뒤 돌려준다."""
    config = config or {}
    branch_prefix = config.get("branch_prefix", "harness-sync/")
    base_branch = config.get("base_branch", default_branch)
    if not isinstance(branch_prefix, str) or not SAFE_BRANCH_PREFIX_PATTERN.fullmatch(branch_prefix):
        raise ConfigFetchError(f"{full_name}: sync.yml branch_prefix 값이 올바르지 않습니다")
    if not isinstance(base_branch, str) or not SAFE_BRANCH_PATTERN.fullmatch(base_branch):
        raise ConfigFetchError(f"{full_name}: sync.yml base_branch 값이 올바르지 않습니다")
    return branch_prefix, base_branch


def select_target_repositories(repositories: list[dict], target_repo: str | None) -> list[dict]:
    if not target_repo:
        return repositories
    return [repository for repository in repositories if repository["full_name"] == target_repo]


def sync_branch_name(branch_prefix: str, base_branch: str) -> str:
    """repo-file-sync-action이 생성하는 sync 브랜치 이름.

    액션은 `path.join(BRANCH_PREFIX, repo.branch)` 로 브랜치를 만든다.
    repo.branch 는 repo 식별자의 '@<branch>' (= base_branch)다.
    예: prefix='update/', base='develop' → 'update/develop'
        prefix='harness-sync/', base='main' → 'harness-sync/main'
    """
    return f"{branch_prefix.rstrip('/')}/{base_branch}"


def has_open_sync_pr(full_name: str, branch_prefix: str, base_branch: str, token: str) -> bool:
    """이미 열린 sync PR(head ref가 정확히 sync 브랜치)이 있는지 확인.

    있으면 동기화 대상에서 제외한다. repo-file-sync-action이 기존 sync 브랜치를
    재사용하면서 동일 내용을 force-push하는 churn을 막기 위함.
    PR이 머지/종료되면 다시 동기화 대상이 된다.

    head ref를 prefix가 아닌 정확한 sync 브랜치 이름으로 비교해야 한다.
    (사람이 만든 '<prefix>...' 작업 브랜치 PR과 충돌하면 안 되므로)
    """
    branch = sync_branch_name(branch_prefix, base_branch)
    # --jq로 head.ref만 뽑아 줄 단위로 받는다. PR 본문/제목에 '][' 같은
    # 문자열이 들어가도 임의의 JSON을 직접 파싱하지 않으므로 안전하다.
    result = subprocess.run(
        [
            "gh", "api",
            f"/repos/{full_name}/pulls?state=open&per_page=100",
            "--paginate",
            "--jq", ".[].head.ref",
        ],
        env={**os.environ, "GH_TOKEN": token},
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        # 조회 실패 시 보수적으로 '없음' 처리하여 동기화는 진행
        return False
    return any(
        line.strip() == branch
        for line in result.stdout.splitlines()
    )


SETTINGS_WITH_HOOKS = ".claude/settings.json"
SETTINGS_BASE = ".claude/templates/settings-base.json"


def resolve_files(
    config: dict | None,
    manifest: dict,
    default_groups: list[str],
) -> list[tuple[str, str]]:
    all_items: dict[str, tuple[str, str]] = {
        item["id"]: (item["src"], item["dest"])
        for item in manifest["items"]
    }
    item_groups: dict[str, list[str]] = {
        item["id"]: item["groups"]
        for item in manifest["items"]
    }

    if config is None:
        selected_groups = default_groups
        overrides: dict[str, bool] = {}
    else:
        # 키만 있고 값이 없으면(null) 웹 화면과 같이 기본값으로 본다. 빈 목록([])은 그대로 둔다
        groups = config.get("groups")
        selected_groups = default_groups if groups is None else groups
        overrides = dict(config.get("overrides") or {})
        # 하위 호환: 구형 exclude/include 형식 지원
        if not overrides and ("exclude" in config or "include" in config):
            for item_id in config.get("exclude", []):
                overrides[item_id] = False
            for item_id in config.get("include", []):
                overrides[item_id] = True

    selected: dict[str, tuple[str, str]] = {}

    for item_id, groups in item_groups.items():
        if any(g in selected_groups for g in groups):
            selected[item_id] = all_items[item_id]

    for item_id, override in overrides.items():
        if isinstance(override, str):
            versioned_id = f"{item_id}@{override}"
            if versioned_id in all_items:
                canonical_dest = all_items.get(item_id, all_items[versioned_id])[1]
                selected[item_id] = (all_items[versioned_id][0], canonical_dest)
            else:
                print(
                    f"Warning: {versioned_id} not in manifest, skipping pin",
                    file=sys.stderr,
                )
        elif override:
            if item_id in all_items:
                selected[item_id] = all_items[item_id]
        else:
            selected.pop(item_id, None)

    # hooks 포함 여부에 따라 settings.json 소스 파일 분기
    if "claude/settings" in selected:
        has_hooks = any(item_id.startswith("claude/hooks/") for item_id in selected)
        dest = selected["claude/settings"][1]
        selected["claude/settings"] = (
            SETTINGS_WITH_HOOKS if has_hooks else SETTINGS_BASE,
            dest,
        )

    return list(selected.values())


def build_sync_config(
    full_name: str,
    files: list[tuple[str, str]],
    base_branch: str,
    source_prefix: str = "",
) -> str:
    """BetaHuhn/repo-file-sync-action용 YAML 설정 문자열을 생성합니다 (레포 1개).

    repo 식별자에 '@<base_branch>'를 붙여 액션이 sync 브랜치를 base_branch에서
    분기하고 PR도 그 브랜치로 보내도록 한다. 이걸 지정하지 않으면 액션이 레포의
    GitHub 기본 브랜치(예: master)에서 분기하는데, base_branch(develop)가 기본
    브랜치보다 앞서 있으면 이미 동기화된 내용이 phantom diff로 PR에 올라온다.

    manifest의 src는 하네스 폴더 기준 경로이고 액션은 워크스페이스 루트 기준으로
    파일을 찾으므로, 하네스가 하위 폴더에 있으면 source_prefix를 앞에 붙인다.
    """
    if not files:
        return "group: []"

    buf = io.StringIO()
    buf.write("group:\n")
    buf.write("  - repos: |\n")
    buf.write(f"      {full_name}@{base_branch}\n")
    buf.write("    files:\n")
    for src, dest in files:
        buf.write(f"      - source: {source_prefix}{src}\n")
        buf.write(f"        dest: {dest}\n")
    return buf.getvalue()


def main():
    app_id = os.environ.get("APP_ID")
    private_key = os.environ.get("APP_PRIVATE_KEY")
    source_prefix = os.environ.get("SOURCE_PREFIX", "")
    if source_prefix and not source_prefix.endswith("/"):
        source_prefix += "/"
    target_repo = os.environ.get("TARGET_REPO")
    sync_targets_url = os.environ.get("SYNC_TARGETS_URL")
    sync_targets_token = os.environ.get("SYNC_TARGETS_TOKEN")
    allowed_owners = parse_allowed_owners(os.environ.get("ALLOWED_OWNERS"))

    if not app_id or not private_key:
        print("Error: APP_ID and APP_PRIVATE_KEY must be set", file=sys.stderr)
        sys.exit(1)
    if not sync_targets_url or not sync_targets_token:
        print("Error: SYNC_TARGETS_URL and SYNC_TARGETS_TOKEN must be set", file=sys.stderr)
        sys.exit(1)

    try:
        registered = fetch_sync_targets(sync_targets_url, sync_targets_token)
    except SyncTargetsError as e:
        print(f"Error: {e}", file=sys.stderr)
        sys.exit(1)
    if not registered:
        # 주소 오설정 등으로 빈 목록이 오면 팀 레포만 동기화되고 실행은 성공으로 끝나므로 화면에 남긴다
        print(
            "::warning title=동기화 대상 목록::DataGSM에 등록된 레포가 0개입니다. HARNESS_SYNC_TARGETS_URL을 확인하세요",
            file=sys.stderr,
        )
    print(
        f"  allowlist: owners={sorted(allowed_owners)} registered={len(registered)} repos",
        file=sys.stderr,
    )

    manifest = load_manifest()
    default_groups: list[str] = manifest.get("defaults", [])

    installations = app_api("/app/installations", generate_jwt(app_id, private_key))
    if not isinstance(installations, list):
        installations = [installations]

    # 레포 단위 matrix (per-repo per-installation)
    matrix: list[dict] = []

    # 보고서용 통계
    total_repos = 0        # 설치에 연결된 전체 레포 수
    skipped_disabled = 0   # enabled: false 로 동기화를 끈 수
    skipped_open_pr = 0    # 열린 sync PR이 있어 건너뛴 수
    skipped_no_files = 0   # 대상 파일이 없어 건너뛴 수
    skipped_config_error = 0  # sync.yml 조회/파싱 실패로 건너뛴 수
    skipped_unregistered = 0  # DataGSM에 등록되지 않아 건너뛴 수
    target_repo_found = False
    target_config_error = False  # 수동 지정한 레포가 설정 조회 실패로 건너뛰어졌는지
    target_unregistered = False  # 수동 지정한 레포가 DataGSM에 등록되지 않았는지

    for inst in installations:
        inst_id = inst["id"]
        try:
            # App JWT는 10분이면 만료되고 레포가 많으면 순회가 그보다 오래 걸리므로 설치마다 새로 만든다
            inst_token = get_installation_token(inst_id, generate_jwt(app_id, private_key))
        except urllib.error.HTTPError as e:
            print(f"Warning: failed to get token for installation {inst_id}: {e}", file=sys.stderr)
            continue

        data = gh_api("/installation/repositories", inst_token)
        repos = data if isinstance(data, list) else data.get("repositories", [])
        repos = select_target_repositories(repos, target_repo)

        for repo in repos:
            full_name = repo["full_name"]
            target_repo_found = target_repo_found or full_name == target_repo

            total_repos += 1
            # 등록 여부를 먼저 확인해 미등록 레포의 sync.yml은 읽지 않는다
            if not is_allowed(full_name, allowed_owners, registered):
                skipped_unregistered += 1
                target_unregistered = target_unregistered or full_name == target_repo
                # 공개 레포의 실행 로그라 외부 설치 레포 이름은 남기지 않고 설치 ID만 남긴다
                print(f"  [{inst_id}] skip — DataGSM 프로젝트에 등록되지 않은 레포", file=sys.stderr)
                continue

            default_branch = repo.get("default_branch", "main")
            try:
                config = get_repo_harness_config(full_name, inst_token)
                # 동기화를 끈 레포는 브랜치 값이 잘못되어도 오류로 세지 않는다
                if config is None or config.get("enabled", True):
                    branch_prefix, base_branch = resolve_branch_settings(full_name, config, default_branch)
            except ConfigFetchError as e:
                skipped_config_error += 1
                target_config_error = target_config_error or full_name == target_repo
                print(
                    f"  [{inst_id}] {full_name}: skip — sync.yml 조회 실패 ({e})",
                    file=sys.stderr,
                )
                # 실행 화면에 annotation으로 남겨 prepare 로그를 열지 않아도 보이게 한다
                print(f"::warning title=sync.yml 조회 실패::{e}", file=sys.stderr)
                continue

            # enabled: false 면 이 레포는 동기화 대상에서 완전히 제외한다.
            # 설정 파일이 없거나 키가 없으면 기본값 true.
            if config is not None and not config.get("enabled", True):
                skipped_disabled += 1
                print(
                    f"  [{inst_id}] {full_name}: skip — enabled: false (동기화 비활성화)",
                    file=sys.stderr,
                )
                continue

            # 로그용 overrides 계산도 sync.yml 값을 순회하므로 같은 try 안에 둔다
            try:
                if config:
                    overrides_log = config.get("overrides") or {
                        k: False for k in config.get("exclude", [])
                    } | {k: True for k in config.get("include", [])}
                    print(
                        f"  [{inst_id}] {full_name}: groups={config.get('groups')} "
                        f"overrides={overrides_log} "
                        f"branch_prefix={branch_prefix} base_branch={base_branch}",
                        file=sys.stderr,
                    )
                else:
                    print(
                        f"  [{inst_id}] {full_name}: no config, using defaults={default_groups} "
                        f"base_branch={base_branch}",
                        file=sys.stderr,
                    )

                files = resolve_files(config, manifest, default_groups)
            except (AttributeError, TypeError, ValueError) as e:
                # 값의 타입이 틀린 설정 하나가 prepare 전체를 멈추지 않게 그 레포만 건너뛴다
                skipped_config_error += 1
                target_config_error = target_config_error or full_name == target_repo
                message = f"{full_name}: sync.yml 값 형식 오류 ({type(e).__name__})"
                print(f"  [{inst_id}] {message}", file=sys.stderr)
                print(f"::warning title=sync.yml 형식 오류::{message}", file=sys.stderr)
                continue
            if not files:
                skipped_no_files += 1
                continue

            # 이미 열린 sync PR이 있으면 건너뛴다 (phantom force-push churn 방지).
            # PR이 머지/종료된 뒤 다음 실행에서 최신 내용으로 다시 동기화된다.
            if has_open_sync_pr(full_name, branch_prefix, base_branch, inst_token):
                skipped_open_pr += 1
                print(
                    f"  [{inst_id}] {full_name}: skip — 열린 sync PR 존재 "
                    f"(branch_prefix={branch_prefix})",
                    file=sys.stderr,
                )
                continue

            language = "en"
            pr_label_enabled = True
            if config:
                language = config.get("language", "en")
                pr_label_enabled = config.get("pr_label", True)

            matrix.append({
                "inst_id": inst_id,
                "repo": full_name,
                "branch_prefix": branch_prefix,
                "base_branch": base_branch,
                "language": language,
                "pr_labels": SYNC_PR_LABEL if pr_label_enabled else "",
                "config": build_sync_config(full_name, files, base_branch, source_prefix),
            })

    if target_repo and not target_repo_found:
        print(f"Error: target repository is not installed: {target_repo}", file=sys.stderr)
        sys.exit(1)
    if target_repo and target_unregistered:
        print(f"Error: target repository is not registered in DataGSM: {target_repo}", file=sys.stderr)
        sys.exit(1)
    # 수동 실행은 그 레포를 동기화하려는 명시적 요청이므로 조용히 성공 처리하지 않는다
    if target_repo and target_config_error:
        print(f"Error: failed to read .harness/sync.yml of target repository: {target_repo}", file=sys.stderr)
        sys.exit(1)

    stats = {
        "installations": len(installations),
        "total_repos": total_repos,
        "attempted": len(matrix),
        "skipped_disabled": skipped_disabled,
        "skipped_open_pr": skipped_open_pr,
        "skipped_no_files": skipped_no_files,
        "skipped_config_error": skipped_config_error,
        "skipped_unregistered": skipped_unregistered,
    }
    print(
        f"  stats: attempted={stats['attempted']}/{total_repos} repos "
        f"(installations={stats['installations']}, "
        f"skip_disabled={skipped_disabled}, "
        f"skip_open_pr={skipped_open_pr}, skip_no_files={skipped_no_files}, "
        f"skip_config_error={skipped_config_error}, "
        f"skip_unregistered={skipped_unregistered})",
        file=sys.stderr,
    )
    gh_output = os.environ.get("GITHUB_OUTPUT")
    if gh_output:
        with open(gh_output, "a") as f:
            f.write(f"stats={json.dumps(stats)}\n")

    print(json.dumps(matrix))


if __name__ == "__main__":
    main()
