# Documentation / 开发文档

The repository root [README](../README.md) is the **user-facing project
homepage**. User policies live at the repository root. Developer records are
grouped here by ownership, not by build number.

| Document | Responsibility |
| --- | --- |
| [CONTRIBUTING](../CONTRIBUTING.md) | Contribution rules, code review, CI, branching, and device-evidence requirements |
| [AI coding assistants](../AGENTS.md) | Assistant-only evidence, communications, permissions and verification boundaries |
| [Current state](development/CURRENT.md) | The accepted runtime architecture, verified constraints and outstanding work (not a build diary) |
| [Decisions](development/DECISIONS.md) | Stable design decisions and their technical rationale |
| [Performance validation](development/PERFORMANCE.md) | Reproducible work-count, latency and device resource measurements |
| [Perfetto trace analysis](development/PERFORMANCE_TRACE_ANALYSIS.md) | Offline trace integrity, queries and attribution limits |
| [Architecture](architecture/README.md) | Runtime ownership, layout, scene, and native fallback contracts |
| [SystemUI reference](reference/systemui-contracts.md) | Public and reusable host contracts; sensitive binary analysis remains private |
| [MIUIX Glass integration](../third_party/miuix-glass/README.md) | Pinned upstream provenance, adaptation boundary and license upkeep |
| [MIUIX background effect](../third_party/miuix-effect/README.md) | Experimental source snapshot, integration and replacement conditions |

User-facing policies: [CHANGELOG](../CHANGELOG.md), [TERMS](../TERMS.md),
[PRIVACY](../PRIVACY.md), [SECURITY](../SECURITY.md),
[Third-party notices](../third_party/NOTICE.md), [Support](SUPPORT.md).

## Reading order

For ongoing development, read [CONTRIBUTING](../CONTRIBUTING.md) → this index →
[Current state](development/CURRENT.md). AI assistants additionally read
[AGENTS.md](../AGENTS.md). Then consult architecture, decisions, release
evidence and third-party references as needed. Live repository/CI and verified
device evidence override stale text.

## Maintenance rules

- Do not retain build-by-build histories as current engineering documents.
  Use Git commits, PRs and CI for dated acceptance evidence.
- A verified source or host observation takes precedence over stale
  documentation; update the **owning** document when behavior changes.
- Keep real dependency attribution and licenses. Keep private ROM binaries, raw
  logs and local analysis tools out of this public repository.
