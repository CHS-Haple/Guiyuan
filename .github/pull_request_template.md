# Summary / 变更概述

Describe the problem, scope, chosen approach and behavior that must remain
unchanged. Follow CONTRIBUTING.md.

## Impact / 影响（按需填写）

- Runtime: affected owner, state source, call chain, lifecycle, cleanup and fallback.
- UI: affected MIUIX surfaces, pinned source/revision and applicable contracts,
  mismatch and verification. For a new or changed upstream API, assess benefit,
  maturity, dependencies/ABI, compatibility, performance and rollback; record
  adopt / isolated experiment / defer.
- Other: relevant dependency, storage, compatibility or workflow changes.

Omit unrelated sections.

## Validation / 验证

- Checks performed and results:
- Device evidence, if required (scenario, Build and SHA):
- Remaining limitations or unverified items:
- Changelog, if required:

CI is not device acceptance. Resolve required checks and deterministic blockers
before merging.

## Maintainer-only release / 维护者发布检查（仅发布或热修复）

- Promotion: exact validated dev SHA, no outstanding required device acceptance
  or runtime blockers, no new feature/fix/cleanup.
- Hotfix: source main SHA and dev sync-back plan.
