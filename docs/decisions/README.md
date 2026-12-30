# Suite decisions

Architecture decisions that span more than one app: the build, the
infrastructure, the shared libraries, and the conventions in
[../CONVENTIONS.md](../CONVENTIONS.md). An app's own decisions live in its
`services/<appNAME>/docs/decisions/`, numbered separately.

| # | Decision | Status |
|---|---|---|
| [0001](0001-one-skeleton-shared-not-copied.md) | One skeleton for every app, shared rather than copied | Accepted |
| [0002](0002-agents-take-work-from-github-issues.md) | Agents take work from GitHub issues and hand it back as pull requests | Accepted |
