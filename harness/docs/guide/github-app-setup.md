---
title: GitHub App 설정
description: AI Harness GitHub App 설치, 권한, secret과 서버 설정
order: 20
---

# GitHub App 설정

GitHub App을 대상 레포에 설치하면 하네스가 설치 범위 안의 `.harness/sync.yml`을 읽고 동기화 PR을 만들 수 있습니다. App을 새로 설치한 레포는 다음 동기화 실행부터 자동으로 대상에 포함됩니다.

같은 App을 두 곳에서 씁니다.

- **동기화 워크플로**(`.github/workflows/datagsm-harness-sync.yaml`): 설치된 레포마다 sync PR을 만듭니다.
- **DataGSM AI 하네스 API**(`datagsm-web`의 `/v1/harness/repositories`): 내 프로젝트 레포의 설정을 보여 주고, 설정 PR을 만듭니다.

## 권한

| 권한 | 용도 |
|------|------|
| Contents (Read & Write) | `.harness/sync.yml`과 manifest 읽기, 동기화 브랜치에 파일 커밋, 설정 PR용 `harness-config/*` 브랜치와 커밋 생성, 요청이 실패하면 그 브랜치 삭제 |
| Pull requests (Read & Write) | 동기화·설정 PR 생성, 제목·대상 브랜치 수정, 최근 PR 조회 |
| Metadata (Read) | 레포 이름, 기본 브랜치, 브랜치 목록, 설치 주소에 쓸 소유자 계정 ID 확인 |

하네스 원본(`harness/sync-manifest.yml`)은 datagsm-server의 `master`에서 읽습니다. 따라서 **datagsm-server에도 App이 설치되어 있어야** API가 동작합니다.

## 동기화 워크플로 secret

동기화 워크플로는 datagsm-server 저장소의 Actions secret으로 App에 인증합니다.

| Secret | 값 |
|--------|----|
| `HARNESS_APP_ID` | GitHub App ID |
| `HARNESS_APP_PRIVATE_KEY` | App private key(`.pem`) 전체 내용 |

```bash
gh secret set HARNESS_APP_ID --repo themoment-team/datagsm-server --body "<App ID>"
gh secret set HARNESS_APP_PRIVATE_KEY --repo themoment-team/datagsm-server < <private-key>.pem
```

## 서버 설정

`datagsm-web`은 환경별 설정 파일로 App에 인증합니다. 배포 워크플로가 `STAGE_WEB_APPLICATION_YAML`, `PROD_WEB_APPLICATION_YAML` secret을 `application-<환경>.yml`로 쓰므로, 두 secret의 yml에 다음 항목을 추가합니다.

```yaml
harness:
  github-app:
    id: "<App ID>"
    private-key: |
      -----BEGIN RSA PRIVATE KEY-----
      ...
      -----END RSA PRIVATE KEY-----
```

- private key는 GitHub이 내려주는 PKCS#1(`BEGIN RSA PRIVATE KEY`)과 PKCS#8(`BEGIN PRIVATE KEY`) 형식을 모두 읽습니다. 한 줄로 넣을 때는 줄바꿈을 `\n`으로 적어도 됩니다.
- 설정이 없으면 서버는 정상으로 뜨고, 하네스 API만 503을 돌려줍니다.
- 원본 위치는 기본값(`themoment-team/datagsm-server`의 `master`, `harness/sync-manifest.yml`)을 쓰며, 바꿔야 할 때만 `harness.source.repository`, `harness.source.ref`, `harness.source.manifest-path`를 지정합니다.

### 지금 동기화 토큰

"지금 동기화"(`POST /v1/harness/repositories/{owner}/{repo}/sync`)는 원본 레포의 동기화 워크플로를 그 레포만 대상으로 실행합니다. 워크플로 실행은 App 권한이 아니라 **datagsm-server 전용 토큰**으로 합니다. App에 Actions 권한을 주면 설치한 모든 레포의 Actions까지 다룰 수 있게 되기 때문입니다.

1. GitHub **Settings → Developer settings → Fine-grained personal access tokens**에서 토큰을 만듭니다.
   - Resource owner: `themoment-team`
   - Repository access: **Only select repositories** → `datagsm-server`
   - Permissions: **Actions: Read and write** (Metadata: Read는 자동으로 붙습니다)
   - 조직이 fine-grained 토큰 승인을 요구하면 조직 관리자의 승인이 필요합니다.
2. 두 환경의 yml에 추가합니다.

```yaml
harness:
  sync:
    token: "<fine-grained token>"
```

- 토큰이 없거나 만료·취소되어 GitHub이 거부하면 지금 동기화만 503을 돌려주고(서버 로그에 `Rejected harness sync token`), 상세 조회의 `latestSyncRun`은 비어 있습니다. 다른 하네스 API는 그대로 동작합니다.
- 실행 결과는 워크플로의 결론을 따릅니다. 레포 하나라도 동기화에 실패하면 report 잡이 실패로 끝나므로 `FAILED`로 보입니다.
- 토큰은 만료일이 있으므로 만료 전에 새로 만들어 두 yml을 함께 바꿉니다.
- 워크플로 파일 이름이 바뀌면 `harness.sync.workflow`를 지정합니다. 기본값은 `datagsm-harness-sync.yaml`이며, `harness.source.ref` 브랜치의 워크플로를 실행합니다.
- 서버는 실행 기록을 저장하지 않고 워크플로의 실행 이름(`Sync AI Harness files · owner/repo`)으로 레포별 최근 실행을 찾습니다.

## App 설정

GitHub App 설정 화면(**Settings → Developer settings → GitHub Apps**)에서 다음을 확인합니다. Callback URL과 사용자 인증 설정은 예전 대시보드가 로그인에 쓰므로, 대시보드를 내린 뒤에 바꿉니다.

- **Privacy policy URL**: `https://github.com/themoment-team/datagsm-server/blob/master/harness/PRIVACY.md`. 이 파일은 develop이 master로 릴리즈된 뒤에 생기므로, 그 전에 바꾸면 링크가 404가 됩니다. 릴리즈 후에 바꾸고, 그때까지 원본 레포의 기존 `PRIVACY.md`는 지우지 않습니다.
- **Callback URL**: 예전 대시보드 로그인용 주소는 더 쓰지 않으므로 지웁니다. DataGSM은 사용자를 GitHub으로 로그인시키지 않습니다.
- **Request user authorization (OAuth) during installation**: 같은 이유로 끕니다.
- **Setup URL**: 비워 둡니다. 설치가 끝나면 화면이 레포 목록이나 상세를 다시 조회해 App으로 설치 여부를 확인합니다.
