# AGENTS.md template

Fill the bracketed placeholders from project detection and the user interview. Delete sections that do not apply. Keep it lean — link to `AGENT_BLUEPRINT.md` for shared rules instead of pasting them (`BP-CORE-07`, `BP-INSTR-05`).

```markdown
# AGENTS

Follows `AGENT_BLUEPRINT.md` (version: [BLUEPRINT_VERSION])

## Project Overview

[One paragraph: what this is, language/framework, key domains.]

## Repository Visibility

- Visibility: public | private (defaults to public when unspecified)
- Before staging or committing, apply `AGENT_BLUEPRINT.md` `[BP-PUBLIC]`.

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

Store a template, not concrete runtime values (`BP-CORE-09`).

​```text
Co-authored-by: [AI_PRODUCT_NAME] <[AI_PRODUCT_EMAIL]>
AI-Provider: [AI_PROVIDER]
AI-Product: [AI_PRODUCT_LINE]
AI-Model: [AI_MODEL]
​```

Write the trailer lines consecutively. A blank line between trailers stops `git interpret-trailers` from parsing the lines above it.

- `AI_PRODUCT_LINE` ∈ `codex | claude | gemini | opencode`, derived from the current tool.
- `AI_PROVIDER` / `AI_MODEL`: runtime-derived at commit time (prefer session metadata > launch overrides > tool config > UI label).
- `AI_MODEL` is the exact runtime model ID (for example, `gpt-5.6-sol`), never a family label such as `GPT-5`.
- `AI_PRODUCT_NAME` / `AI_PRODUCT_EMAIL`: resolved from the model name via the tiered lookup in `references/commit-attribution.md`.
- Fill at commit time; never persist filled values here. Multi-model commits: see `references/commit-attribution.md`.

## Validation Commands

| Level | Command | When |
|-------|---------|------|
| 1 | `[format/lint]` | After every change |
| 2 | `[build/compile]` | After code changes |
| 3 | `[test]` | Before completing work |
| 4 | `[e2e]` | After UI changes |

## Execution Modes

See `AGENT_BLUEPRINT.md` `Execution Modes` for the full policy.

- `roadmap/` is the canonical planning surface; the referenced work unit is the source of scope.
- Work-unit IDs use [3]-digit zero-padded prefixes: `[ID]-[slug].md`.
- Apply the validation commands above when their triggers fire.
- Keep changes minimal and scoped to the requested work unit.
- Require user confirmation before `git commit`, dependency install/upgrade, and network side effects.
- Before using a vendor-hosted feature (for example, Claude Artifacts), confirm with the user unless they asked for it. Apply `AGENT_BLUEPRINT.md` `[BP-VENDOR]`.
- Stopping for clarification when scope is ambiguous is acceptable.

## Never Run

- `[command]` — [why]

## Project-Specific Rules

- [constraints, data sensitivity, architectural boundaries — ground these in detection + recon]
- [`BP-WRITE-04` exemptions: files or sections that carry persuasive voice, or "none"]

## Herdr Tab Naming

- Herdr tab naming `[BP-WF-HERDR]`: rename a tab only when the user asks.
  Use `herdr-app` and `hc` by default.
  When asked, run `herdr-app ls`.
  Use `HC_TERMINAL_ID` to find the terminal's containing tab when available.
  If that terminal is absent from a successful listing, verify it with `hc get "<terminal ID>"`.
  If only the core terminal is verified and it has no tab, report that there is no tab to rename.
  If desktop discovery does not verify the caller and `HERDR_ENV=1`, run `herdr pane current --current` for the legacy TUI.
  Verify caller identity against task context, agent kind, and directory before renaming.
  For the desktop app, run `herdr-app do tab.rename --id "<resolved-tab-id>" --name "<label>"`.
  For the TUI, run `herdr tab rename "<resolved-tab-id>" "<label>"` with the returned tab ID.
  Use one relevant emoji and at most five task words for `<label>`.
  Run each Herdr command as its own shell call.
  On a sandbox connection denial, retry once with elevated permissions per `BP-WF-HERDR-04`.
  On missing IDs or conflicting metadata, repeat discovery in the selected interface.
  Never select a target from focus, list order, or directory alone.
  After renaming, repeat discovery and check the verified tab's label.
  If identity remains unresolved or access fails, report the reason and continue the task.
  Follow `AGENT_BLUEPRINT.md` `[BP-WF-HERDR]` for discovery, recovery, and Codex permission rules.

## Skills (optional)

- When [trigger], read and follow `[path]/SKILL.md` before acting.
- Treat `[path]/SKILL.md` as canonical; client-specific skill metadata is only a discovery adapter.

## Learning Log (optional)

- When `MISTAKES.md` exists, after scoping a task, search it for relevant prior failures before implementation. Apply `AGENT_BLUEPRINT.md` `[BP-WF-LEARN]`.

## Human Contributions (optional)

- During work and at milestones or session end, maintain `docs/human-contributions.md` per `[BP-WF-HUMAN]`.

## References

- For operating rules, see `AGENT_BLUEPRINT.md`.
- For work units and execution prompts, see `roadmap/`.
- For decision records, see `AGENT_BLUEPRINT.md` `[BP-DECISIONS]`.

## Key Files

- `[path]` — [purpose]

## User Profile (optional)

See `.agent-profile.md` (git-ignored) for interaction preferences.

## Response Style

Before every user reply, apply `AGENT_BLUEPRINT.md` `[BP-WF-PROFILE]`.
```

Note: in the real file, the trailer fence is a normal ```` ``` ```` block; the zero-width characters above only prevent nesting issues inside this template-of-a-template.
