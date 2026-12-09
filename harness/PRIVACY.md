# Privacy Policy

**Effective date:** 2026-11-30 (previous version: 2025-05-26)

AI Harness ("the App") is a GitHub App operated by the DataGSM team. It distributes AI tool configuration files across repositories in two ways:

- **Automated sync** runs in GitHub Actions in the `themoment-team/datagsm-server` repository and opens sync pull requests in repositories where the App is installed and that are registered to a DataGSM project or owned by the DataGSM team. Other installations are skipped: their files and `.harness/sync.yml` are not read.
- **The DataGSM AI Harness page** lets a signed-in DataGSM user view and change the sync settings of GitHub repositories registered to their DataGSM projects. The DataGSM web server calls the GitHub API with the App's credentials on the user's behalf.

This policy describes what data the App accesses and how it is handled.

## Data Accessed

The App requests the following GitHub permissions:

| Permission | Purpose |
|------------|---------|
| **Contents** (Read & Write) | Read `.harness/sync.yml` and the harness manifest; write synced configuration files on sync branches; on a user's request, create a `harness-config/*` branch and commit an updated `.harness/sync.yml`, and delete that branch if the request fails |
| **Pull requests** (Read & Write) | Open sync and settings pull requests, update their title and base branch, and list recent pull requests to show sync history |
| **Metadata** (Read) | Read repository names, default branches and branch lists, and the public account ID of a repository owner to build the installation link |

When a user asks to sync a repository now, the DataGSM web server starts the sync workflow in `themoment-team/datagsm-server` for that repository and reads that workflow's recent runs to show sync status. It does this with a separate token that can only access the Actions of `themoment-team/datagsm-server`, not with the App. The run name includes the target repository name and, like other runs of that public repository, is publicly visible.

The DataGSM web server only accesses repositories that are registered to a DataGSM project the signed-in user applied for or participates in. Which repositories a user may manage is decided by DataGSM project membership, which DataGSM stores as part of its own project data. It is not taken from GitHub.

## Data Storage

- **Automated sync** runs entirely within GitHub Actions runners, which are ephemeral. No data persists after a workflow run completes, except a short-lived run result kept as a workflow artifact for 3 days. Before syncing, the workflow asks the DataGSM web server for the names of repositories registered to DataGSM projects, authenticated with a shared token; the response contains repository names only.
- **The DataGSM web server** does not store repository contents, pull requests or other data read from GitHub in its database. Each request reads the current state from GitHub.
- The DataGSM web server keeps installation tokens in memory until shortly before they expire (at most 1 hour). They are not written to disk or to the database.
- The DataGSM web server records a log entry for each request and response. Each entry includes the client IP address, User-Agent, request path (which contains the repository owner and name), request body such as the selected sync items, and the full response body. For AI Harness requests the response body contains data read from GitHub: the `.harness/sync.yml` content of the target branch, branch lists, recent pull request titles and links, and sync settings. Error details from GitHub API calls are logged as well. These logs are stored in AWS CloudWatch (`ap-northeast-2`), kept for 30 days and used only to operate and debug the service.

## Data Sharing

No data is transmitted to third parties other than the infrastructure provider that hosts the DataGSM web server and its logs (AWS). The App communicates only with the GitHub API, using installation tokens scoped to the repositories it is installed on.

## Personal Data

The App does not collect personal data from GitHub beyond repository metadata (repository name, owner login and owner account ID) returned by the GitHub API. This information is used only to route sync operations, show sync status and build installation links.

Pull requests created from the DataGSM AI Harness page are authored by the App, not by the requesting user, and do not include the user's name or account.

## Security

Authentication uses short-lived GitHub App installation tokens (valid for 1 hour) generated at runtime. The App private key is held as an encrypted GitHub Actions secret and in the DataGSM web server's deployment configuration. It is never sent to clients. The token used to start the sync workflow is held only in the DataGSM web server's deployment configuration and is never sent to clients either.

## Contact

For questions or concerns about this policy, open an issue at:
https://github.com/themoment-team/datagsm-server/issues
