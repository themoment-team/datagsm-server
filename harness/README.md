# AI Harness

> Distribute AI tool configurations across all your repositories — automatically.

A central hub that shares Claude and Codex skills/agents/hooks and Gemini settings with every DataGSM project repository that installs the GitHub App. The source lives in the `harness/` directory of the datagsm-server repository. Add a new project in seconds; no manual config editing required.

## How It Works

1. Changes under `harness/` reach `master` → the `datagsm-harness-sync` workflow triggers
2. The workflow discovers every repository where the App is installed (across orgs and personal accounts) and keeps only repositories registered to a DataGSM project or owned by an allowed owner
3. A PR is opened in each target repo with the updated files

A repository joins the next sync once it is registered to a DataGSM project and the App is installed — no `sync.yml` edits needed. Installations outside that list are skipped and listed in the run summary.

## Documentation

The guide is kept as Markdown in `docs/guide/`:

- [Getting Started](docs/guide/getting-started.md) — end-to-end setup for harness operators
- [GitHub App Setup](docs/guide/github-app-setup.md) — App installation, permissions, secrets, and server configuration
- [Sync Configuration](docs/guide/sync-configuration.md) — control what each repo receives via `.harness/sync.yml`
- [Conventions](docs/guide/conventions/global.md) — commit, PR, and skill authoring conventions

Project instructions live in each repository’s `AGENTS.md` and are not synced. Skills and agents also work without that file by consulting existing convention documents and code. See [project instruction rules](docs/guide/conventions/global.md#프로젝트-지침-agentsmd).

## Directory Docs

- [Claude Skills](.claude/skills/README.md)
- [Claude Agents](.claude/agents/README.md)
- [Codex Skills](.agents/skills/README.md)

## License

MIT License
