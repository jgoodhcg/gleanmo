# Alignment rubric and report

For aligning a repo that already follows the blueprint (`[BP-ALIGN]`). Check the rules below, then emit the report in the **exact** format at the bottom (`[BP-ALIGN-REPORT]`). Run `scripts/check.sh` first for a fast structural baseline.

## Rule check

Verify each and record PASS/FAIL with one line of evidence:

| Rule | Check |
|------|-------|
| BP-CORE-01 | `AGENTS.md` exists and references `AGENT_BLUEPRINT.md` |
| BP-CORE-02 | `roadmap/index.md` exists |
| BP-CORE-03 | Each `roadmap/[ID]-[slug].md` opens with valid YAML frontmatter (required fields present) |
| BP-CORE-05 | Policy states commits happen only after user approval |
| BP-CORE-06 | Alignment responses use this report format |
| BP-CORE-09 | `AGENTS.md` stores a trailer **template**, not concrete co-author/provider/model values |
| BP-CORE-12 | Policy does not suppress completion reporting; the agent names checks that ran and checks that did not |
| BP-CORE-13 | When `skills/` exists, `AGENTS.md` lists each shared skill's trigger and canonical path |
| BP-CORE-14 | `AGENTS.md` surfaces automatic triggers (session start or pre-work) with rule ID and exact command, and surfaces on-request workflows (including Herdr tab renaming: "only when the user asks") as one-line triggers pointing to their canonical skill or blueprint section |
| BP-CORE-15 | `AGENTS.md` surfaces `[BP-PUBLIC]` before staging or committing; `.gitignore` follows `[BP-PUBLIC-IGNORE]` |
| BP-RM-DOR | Every `ready` work unit satisfies the Definition of Ready (Intent, Specification, Validation, Scope, Context concrete; no Open Questions) |
| BP-RM-FRONTMATTER | Frontmatter includes title, status, description, created, updated, tags, priority |
| BP-ADOPT-02 | `references/` sits beside the blueprint with all four companion files, including `sources.md` |
| BP-VERSION | `AGENTS.md` carries the same version string as the blueprint frontmatter |
| BP-AGENT-WRAPPER | A `CLAUDE.md` wrapper, if present, loads `AGENTS.md` via an unquoted `@AGENTS.md` import whose target resolves — not a prose pointer or a backticked/fenced one, which load nothing silently |
| BP-INSTR-09 | `AGENTS.md` and work units use one term per concept; no check/confirm/ensure rotation |
| BP-INSTR-10 | Requirements in `AGENTS.md` and work units read `must`/`can`/`will`, not `should`/`may`/`might`/`could` |
| BP-WRITE-04 | `AGENTS.md` declares its persuasive-text exemptions, or states "none" |
| BP-ENV-SCRIPTS | Project scripts use the reserved names from `[BP-ENV-SCRIPTS]`; conflicts were listed for the user at alignment, and kept ones are recorded as deviations in `AGENTS.md` (`## Environment`) |

Status lives in frontmatter, not prose. `done`/`dropped` units belong in `roadmap/archived/`.

## Patch discipline

Propose a **minimal** patch plan for each FAIL. Apply focused edits, then run the project's validation commands and re-run `check.sh`. Do not redesign working policy or expand scope.

## Required report format (reproduce exactly)

```markdown
# Alignment Report

## Blueprint
- Version: [e.g. 2026-06-14]

## Rule Check
| Rule ID | Status (PASS/FAIL) | Evidence | Action |
|---|---|---|---|
| BP-CORE-01 | PASS | `AGENTS.md` references blueprint | n/a |

## Patch Plan
1. [minimal change]

## Applied Changes
- `[file path]`: [what changed]

## Validation
- `[command]`: [pass/fail + brief output]

## Open Questions
- [only unresolved decisions]
```
