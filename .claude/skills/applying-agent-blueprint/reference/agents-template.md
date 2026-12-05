# AGENTS.md template

Fill the bracketed placeholders from project detection and the user interview. Delete sections that do not apply. Keep it lean — link to `AGENT_BLUEPRINT.md` and `skills/` for shared workflows instead of pasting them (`BP-CORE-07`, `BP-INSTR-05`).

```markdown
# AGENTS

Follows `AGENT_BLUEPRINT.md` (version: [BLUEPRINT_VERSION])

## Project Overview

[One paragraph: what this is, language/framework, key domains.]

## Repository Visibility

- Visibility: public | private (defaults to public when unspecified)
- Before staging or committing, read and follow `skills/git-commit/SKILL.md` (or apply `AGENT_BLUEPRINT.md` `[BP-PUBLIC]` and `[BP-WF-COMMIT]`).

## Stack

- [Language + version]
- [Framework/runtime]
- [Database]
- [Infra/deploy target]

## Environment

- Version manager: [uv | nvm | mise | rustup | built-in]
- Version file: [.python-version | .nvmrc | rust-toolchain.toml | …]
- Lockfile: [uv.lock | package-lock.json | Cargo.lock | …]
- Setup: `[single bootstrap command]`
- Script-name deviations: [none, or reserved names not used and why — see `[BP-ENV-SCRIPTS]`; omit when the project has no script runner]
- Worktree root (only with `[BP-WF-HANDOFF]`): `../[main checkout folder].worktrees/` (sibling of the main checkout; e.g. `~/projects/[name].worktrees/`)

## Commit Trailer Template

​```text
Co-authored-by: [AI_PRODUCT_NAME] <[AI_PRODUCT_EMAIL]>
AI-Provider: [AI_PROVIDER]
AI-Product: [AI_PRODUCT_LINE]
AI-Model: [AI_MODEL]
​```

Fill consecutively at commit time (no blank lines, never store runtime values here) per `references/commit-attribution.md` (`BP-CORE-09`).

## Validation Commands

| Level | Command | When |
|-------|---------|------|
| 1 | `[format/lint]` | After every change |
| 2 | `[build/compile]` | After code changes |
| 3 | `[test]` | Before completing work |
| 4 | `[e2e]` | After UI changes |

## Execution Modes

- `roadmap/` is the canonical planning surface; work-unit IDs use [3]-digit prefixes (`[ID]-[slug].md`).
- Confirm with the user before `git commit`, installs, upgrades, destructive actions, or external network side effects.
- Before using a vendor-hosted feature (for example, Claude Artifacts), confirm with the user unless they asked for it (`AGENT_BLUEPRINT.md` `[BP-VENDOR]`).
- Stop for clarification when scope is ambiguous.

## Never Run

- `[command]` — [why]

## Project-Specific Rules

- [constraints, data sensitivity, architectural boundaries — ground these in detection + recon]
- [`BP-WRITE-04` exemptions: files or sections that carry persuasive voice, or "none"]

## Skills & Triggers

- When asked to rename a Herdr tab (only when the user asks), read and follow `skills/herdr-tab-rename/SKILL.md` (or `AGENT_BLUEPRINT.md` `[BP-WF-HERDR]`) before acting.
- When [trigger], read and follow `skills/[name]/SKILL.md` before acting.
- Treat `skills/` as canonical; client-specific skill metadata is only a discovery adapter.

## Optional Workflows (delete unused)

- Learning log: when `MISTAKES.md` exists, search it after scoping a task before implementation (`AGENT_BLUEPRINT.md` `[BP-WF-LEARN]`).
- Human contributions: maintain `docs/human-contributions.md` at milestones or session end (`AGENT_BLUEPRINT.md` `[BP-WF-HUMAN]`).
- Visual timeline: before UI edits, capture a baseline series tick (`AGENT_BLUEPRINT.md` `[BP-WF-VISUAL]`).
- Decision artifacts: for high-impact or irreversible decisions, follow `AGENT_BLUEPRINT.md` `[BP-DECISIONS]`.

## Key Files

- `[path]` — [purpose]

## User Profile & Response Style

- See `.agent-profile.md` (git-ignored) for interaction preferences (optional; create on init or alignment).
- Before every user reply, apply `AGENT_BLUEPRINT.md` `[BP-WF-PROFILE]`.
```

Note: in the real file, the trailer fence is a normal ```` ``` ```` block; the zero-width characters above only prevent nesting issues inside this template-of-a-template.
