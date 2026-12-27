# CI trust boundary and APK releases

Only GitHub account **TimDumol**, immutable account ID **49169**, may authorize
CI in **TimDumol/dict2anki**. Changing the account requires reviewing both the
workflow conditions and authorization code.

## Authorization

The workflow accepts ordinary pushes to `main` and PR open/synchronize/reopen
notifications targeting `main`. There is no manual, schedule, `workflow_run`, tag,
or plain `pull_request` entry point. Every executable job depends on the gate.
The outer condition checks repository identity, owner ID, actor ID, sender ID,
and rerun initiator. The gate independently resolves the rerun initiator's ID. Every downstream job
also checks the rerun initiator, including individual-job reruns that reuse an
earlier authorization job's outputs.

PR workflow code comes from the trusted default branch (`pull_request_target`),
so a PR cannot edit away its own gate. Before checkout, GitHub's API must confirm:

- The PR author is the owner, it is open, and both repositories are this repository.
- The current head matches the event head, and the complete PR commit list ends there.
- Every commit's linked author is the owner; its committer is also the owner, or
  GitHub's verified `web-flow` account for web edits/merges with the owner as author.

Pushes must be fast-forwards to existing `main`. Every introduced commit is
checked, including paginated comparisons. Force pushes, initial branch creation,
missing/unlinked users, bots (including Dependabot), incomplete API responses,
and changes exceeding 250 commits fail closed. Owner-triggered merges of
third-party-authored commits fail too. Rebase or squash only code you deliberately
adopt; GitHub-linked author metadata is not cryptographic proof of authorship.
The authenticated owner action is the authorization boundary. Protect the owner
account and write access: an owner can always change the workflow on `main`.

Only after authorization do scanners and Gradle check out the exact approved SHA,
with credential persistence disabled and read-only tokens. No repository secrets
are supplied. PRs cannot publish releases. Jobs use fresh GitHub-hosted runners,
fixed action commit SHAs, no dependency/build caches, bounded timeouts, and a
checksum-verified Gradle distribution. The release job checks out no source and
executes no downloaded build code; only that job has `contents: write`.

`node .github/tests/authorization.test.cjs` exercises the actual inline gate with
mocked GitHub responses, including rejected bots, forks, unauthorized reruns,
changed heads, and multi-page push comparisons. It also runs in build CI.

## Repository settings

Workflow files cannot enforce repository-level policy. The connected GitHub
integration used for this review cannot inspect or change Actions policy or
branch rules. In repository Settings → Actions → Policies:

- Limit workflow execution to TimDumol, if account/event policies are available.
- Permit `push` and this audited `pull_request_target` workflow. GitHub now blocks
  `pull_request_target` by default in affected public repositories; without an
  explicit allow policy, PR jobs will not run. Do not enable plain PR workflows
  as a substitute: a PR could remove their workflow-level ownership checks.
- Require full-length action SHA pins. Restrict allowed actions to the exact
  official `actions/*` dependencies referenced in the workflow.
- Keep default workflow permissions read-only and PR creation/approval disabled.
- Protect `main` against non-owner writes, force pushes, and deletion. Enforce
  CODEOWNERS review for workflow/build changes. Do not add a bot bypass.

The job-level guards remain necessary even with repository-level restrictions.
A denied event may appear as a skipped workflow, but runs no build/scanner jobs.
GitHub Actions policies apply to this repository; forks control their own CI.

## APKs

Successful authorized main pushes publish a unique `ci-<full commit SHA>`
prerelease with two APKs and `SHA256SUMS`, after tests, lint, and all three scans
pass. Successful PRs produce only seven-day workflow artifacts. Releases are
never overwritten by reruns.

- `dict2anki-debug.apk`: installable, debuggable, signed with the runner's
  ephemeral debug key. Different runs have different keys, so installing a new
  CI APK over an existing installation usually requires uninstalling first,
  which deletes local data. Export anything important first.
- `dict2anki-release-unsigned.apk`: non-debuggable release build, **not installable
  until signed** with your own persistent signing key. Production signing is
  intentionally not configured; no private signing keys enter CI or Git history.

These APKs are CI builds, not a production distribution with stable signing.
SHA-256 asset checksums detect corruption; they do not prove publisher identity.

## Review and validation

The review found and removed silent plaintext preference fallback after Android
Keystore/encrypted-preference failure. The app now displays an unlock/retry error
without falling back or deleting encrypted data. Any old plaintext fallback file
is no longer read; both preference filenames remain excluded from backups.
Private signing files, local environment files, and APKs are ignored by Git.

Foxguard's two additional path findings were fixed private paths or numeric test
filenames, so narrowly documented exceptions were added. Foxguard cannot parse
five existing Kotlin files; those files were inspected manually. Scanners do not
prove the absence of vulnerabilities or leaked credentials. Instrumented device
and emulator suites are not part of this CI; unit tests, Android lint, debug and
release compilation, full-history/current-file Gitleaks scans, Foxguard, and
zizmor run automatically. Dependencies remain a supply-chain trust dependency.

## References

- [GitHub: secure use reference](https://docs.github.com/en/actions/reference/security/secure-use)
- [GitHub: securely using pull_request_target](https://docs.github.com/en/actions/reference/security/securely-using-pull_request_target)
- [GitHub: workflow contexts and rerun actors](https://docs.github.com/en/actions/reference/workflows-and-actions/contexts)
- [GitHub: governing workflow execution](https://docs.github.com/en/actions/how-tos/administer/control-workflow-execution)
