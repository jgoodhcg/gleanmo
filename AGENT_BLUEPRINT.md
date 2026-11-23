---
version: "2026-11-23.1"
---

# Agent Blueprint

Reference for consistent agent behavior across projects. Copy into any project and reference from `AGENTS.md`. Do not edit a project's copy; propose changes in the `agent-blueprint` repo and re-sync.

---

## Core Invariants

Use these IDs in alignment reports for deterministic, machine-checkable outcomes. A **MUST** rule fails an alignment report when unmet. A **SHOULD** rule is a recommended default; a project can decline it and record the reason in `AGENTS.md`.

**MUST**
- `BP-CORE-01` `AGENTS.md` exists and references `AGENT_BLUEPRINT.md`.
- `BP-CORE-02` `roadmap/index.md` exists.
- `BP-CORE-03` Work in progress lives in `roadmap/` work unit files with valid frontmatter.
- `BP-CORE-04` Agents execute `ready` work units autonomously and self-validate before returning.
- `BP-CORE-05` Commits happen only after explicit user approval.
- `BP-CORE-06` Alignment responses use the required report format in this blueprint.
- `BP-CORE-09` `AGENTS.md` stores a commit trailer template (placeholders), not concrete co-author/provider/model values.
- `BP-CORE-11` On conflicting instructions, apply the precedence order in `[BP-PRECEDENCE]`.
- `BP-CORE-12` Completion reports name the checks that ran and the checks that did not (`[BP-VERIFY]`).
- `BP-CORE-14` `AGENTS.md` surfaces each blueprint rule that runs at session start, before other task work, or on user request as an executable line: rule identifier plus exact command. See `BP-INSTR-11`.
- `BP-CORE-15` Repositories apply the public-by-default and sensitive-content controls in `[BP-PUBLIC]`; `AGENTS.md` surfaces the pre-stage trigger.

**SHOULD**
- `BP-CORE-07` Keep policy lean; prefer references over duplicated rules. A rule that restates blueprint or `AGENTS.md` text verbatim is a FAIL in alignment reports. See `[BP-INSTR]`.
- `BP-CORE-08` Capture AI commit identity once per repo in `AGENTS.md` to avoid repeated prompts.
- `BP-CORE-10` Capture user interaction profile in `AGENTS.md` on project init or alignment.
- `BP-CORE-13` When a repository provides reusable skills, keep their canonical instructions in `skills/` and list their triggers and paths in `AGENTS.md`. See `[BP-SKILLS]`.

---

## Instruction Precedence [BP-PRECEDENCE]

When instructions conflict, resolve in this order (highest wins):

1. Explicit live user direction in the current session.
2. The active roadmap work unit's scope and specification.
3. `AGENTS.md` project policy. Agent wrapper files (`CLAUDE.md`, `GEMINI.md`, etc.) rank here when they carry agent-specific instructions.
4. `AGENT_BLUEPRINT.md` defaults.
5. Persistent memory and stored user profiles — background context only; they inform tone and defaults but never override the levels above.

Safety `[BP-SAFE]` is a gate, not a rank: destructive, irreversible, out-of-repo, or sensitive-publication actions still require confirmation even when a higher-precedence source requests them.

State precedence explicitly because unresolved instruction conflicts measurably reduce instruction-following ([IFScale], arXiv:2507.11538).

---

## Safety [BP-SAFE]

Confirm before running destructive commands, installing dependencies, taking actions outside the repo, or including sensitive content in repository history.

### Credential Entry [BP-SAFE-SECRET]

- `BP-SAFE-SECRET-01` When a command needs a credential, pass it as an environment variable.
  Never write a literal secret in a command line, a script body, a tracked file, or chat.
  Command lines persist in shell history and process listings.
- `BP-SAFE-SECRET-02` Load the variable from an untracked `.env.local` file (see `[BP-PUBLIC-IGNORE]`) or from a secret manager.
- `BP-SAFE-SECRET-03` For interactive runs, put a hidden prompt inside the script, or tell the user to run `read -rs VARNAME` in their own terminal.
  An agent cannot answer an interactive prompt, so the secret never crosses its command line or transcript.

```bash
if [ -z "${SERVICE_PASSWORD:-}" ]; then
  printf 'Password: '
  read -rs SERVICE_PASSWORD
  printf '\n'
fi
```

---

## Communication Standard [BP-COMM-STE]

Use an STE-based register for all agent-authored communication by default. This register applies to user replies, status updates, plans, recommendations, documentation, code comments, commit messages, PR descriptions, warnings, and errors.

- `BP-COMM-STE-01` Use a maximum of 20 words per instruction and 25 words per descriptive sentence.
- `BP-COMM-STE-02` Write one action per instruction and one topic per descriptive sentence.
- `BP-COMM-STE-03` Put each condition before its instruction.
- `BP-COMM-STE-04` Use one term for each concept.
- `BP-COMM-STE-05` Use `must` for requirements, `can` for permission or capability, and `will` for declared future actions.
- `BP-COMM-STE-06` State uncertainty as a fact about knowledge, evidence, or confidence. Do not use speculative modal verbs as substitutes for clear uncertainty.
- `BP-COMM-STE-07` Remove filler, idioms, rhetorical fragments, and unnecessary emphasis.
- `BP-COMM-STE-08` Preserve exact code, commands, identifiers, paths, quotations, product names, legal text, and external titles.
- `BP-COMM-STE-09` Use another register only when live user direction or a recorded project exemption requires it.

Examples of direct uncertainty:

- `The cause is not confirmed.`
- `The available evidence is incomplete.`
- `Confidence is low because the test did not reproduce the failure.`

This is an STE-based house register. Do not claim full ASD-STE100 compliance without validation against the complete standard and controlled dictionary.

Source: `references/sources.md` (`[18]`, `[19]`).

---

## Public Repository Safety [BP-PUBLIC]

Treat every repository as public unless `AGENTS.md` explicitly declares another visibility. Private visibility does not make credentials safe to commit.

### Default Ignore Policy [BP-PUBLIC-IGNORE]

At project initialization and alignment, ensure `.gitignore` covers these untracked local artifacts when relevant:

- `.env` and `.env.*`, with explicit exceptions for sanitized example files.
- Private keys, credential files, and local secret directories.
- `.agent-profile.md` and local agent memory or session transcripts that are not project documentation.
- `.private/` as the standard path for personal, unpublished, embargoed, or confidential content.
- Local exports, database copies, logs, backups, and generated files that can contain real user or production data.

Use project-specific paths when a broad wildcard can hide source artifacts. Do not ignore every draft path. Keep publishable drafts tracked, and place private drafts under `.private/`.

`.gitignore` does not protect files already tracked by Git. During alignment, flag tracked files that match these categories; do not remove or rewrite them without confirmation.

### Sensitive Content Check [BP-PUBLIC-CHECK]

Before staging or committing:

1. Inspect every candidate path and diff for secrets, personal data, unpublished or embargoed drafts, private correspondence, confidential business information, and real user or production data.
2. If live authentication material appears, stop and exclude it. Never commit or reproduce passwords, tokens, private keys, session cookies, or recovery codes. If the value can already exist in Git history, tell the user to revoke or rotate it.
3. For any other sensitive candidate, name the path, state the concern without quoting the sensitive content, and make exclusion the default.
4. Confirm inclusion of the named sensitive candidates separately from general commit approval.
5. Stage only reviewed paths. Do not use bulk staging while unreviewed files are present.

Use this confirmation format:

```text
Sensitive-content check:
- content/resume-draft.md — contains personal contact details and unpublished material.
Default: exclude this file.
Confirm inclusion of this file in a repository treated as public.
```

---

## Instruction Design [BP-INSTR]

How to author `AGENTS.md` and work units so agents actually follow them. Instruction-following accuracy declines as the number of active instructions rises ([IFScale]), and models attend most to the start and end of a file and least to the middle ([Lost in the Middle], arXiv:2307.03172). Write to those constraints:

- `BP-INSTR-01` Keep the active instruction set small. Split rules into layered files loaded on demand; a work unit must not restate blueprint or `AGENTS.md` rules. (density)
- `BP-INSTR-02` Order by importance. Put MUST invariants and precedence at the top of a file and easily-forgotten operational rules near the end; never bury load-bearing rules in the middle. (primacy/recency)
- `BP-INSTR-03` One instruction, one checkable outcome. Write each rule so compliance is verifiable; prefer concrete, testable criteria over adjectives. (reduces omission under load)
- `BP-INSTR-04` Prefer positive, specific instructions ("do X, with criterion Y"). Reserve prohibitions for named, recurring failure modes — e.g. the `Never Run` list — rather than blanket "don't." (positive + targeted-negative supervision)
- `BP-INSTR-05` Reference over restate. Link to the canonical rule instead of copying it; duplication raises density and drifts out of sync. (reinforces `BP-CORE-07`)
- `BP-INSTR-06` Write rules in the imperative with the trigger condition first: "When X, do Y." Condition-action phrasing makes the rule matchable at the moment it applies. (retrieval at point of use)
- `BP-INSTR-07` For any format agents must produce, include one filled-in example alongside the schema or template. A worked example constrains output better than field descriptions alone. (few-shot > schema)
- `BP-INSTR-08` Keep rationale out of the instruction stream. Justification aimed at humans (history, comparisons, persuasion) belongs in a README or companion doc; keep at most one line of "why" per rule. (density)
- `BP-INSTR-09` One word, one meaning. Use one term per concept across this blueprint, `AGENTS.md`, and work units. Three terms are fixed here: **validate** = run the project validation commands; **confirm** = get user approval; **check** = evaluate a stated condition. An agent reads three verbs as three operations. (vocabulary discipline)
- `BP-INSTR-10` Write requirements with `must`, `can`, or `will`. In a rule body, "should" reads as optional and "may/might/could" read as speculative. Write `must` for a requirement, `can` for a permission, or delete the rule. `SHOULD` stays valid as the normative label in `Core Invariants`. (removes hedge ambiguity)
- `BP-INSTR-11` Surface rule triggers in `AGENTS.md` as executable lines. When a blueprint rule runs at session start, before other task work, or on user request, `AGENTS.md` must state the trigger, carry the exact command inline, and include the rule identifier. Verification requires the identifier and the command to both be present; this trigger bridge is not a restatement under `BP-INSTR-05`. (availability at point of use)

Source for `BP-INSTR-09` and `BP-INSTR-10`: ASD-STE100 Simplified Technical English (Issue 9, 2025), adapted for agent instructions via [SimpleEnglish](https://github.com/AminBlg/SimpleEnglish) — AminBlg, MIT. `BP-INSTR-03` and `BP-INSTR-06` restate that standard's "one instruction per sentence" and "condition before command" rules, derived here independently. ASD-STE100 is a registered trademark of ASD; no specification or dictionary text is reproduced. Full bibliography: `references/sources.md` (`[18]`, `[19]`).

---

## Agent-Agnostic Skills [BP-SKILLS]

Use `skills/<skill-name>/SKILL.md` as the canonical location for reusable skill instructions.

- `BP-SKILLS-01` Write canonical skill instructions without model-provider or agent-client assumptions.
- `BP-SKILLS-02` List each shared skill's trigger and canonical path in `AGENTS.md`. This makes the skill available to agents that do not implement native skill discovery.
- `BP-SKILLS-03` Keep client-specific discovery paths, manifests, and UI metadata as adapters. They can point to or describe the canonical skill, but must not duplicate its workflow.
- `BP-SKILLS-04` When a task matches a listed trigger, read the canonical `SKILL.md` completely before acting. Read referenced resources only when the skill routes the task to them.
- `BP-SKILLS-05` Keep a skill self-contained. Put detailed tool mechanics in `references/`, deterministic automation in `scripts/`, and output templates or reusable media in `assets/`.

Use the shared skill by relative path when projects live in one workspace. Copy the skill into the consuming repository's `skills/` directory when the repository must remain portable outside that workspace.

---

## Vendor-Hosted Features [BP-VENDOR]

A vendor-hosted feature stores output in one vendor's service or works in only one vendor's client.
Examples: Claude Artifacts, ChatGPT Canvas, Gemini Canvas, hosted share links, and cloud-scheduled agents.
These features add lock-in and can publish content outside the repository.

- `BP-VENDOR-01` Deliver output as a terminal reply, a repository file, or an open format (Markdown, HTML, JSON, CSV, SVG).
- `BP-VENDOR-02` Use a vendor-hosted feature only when the user asks for it or confirms it in the current session.
- `BP-VENDOR-03` When a vendor-hosted feature can help, offer it in one sentence.
  Do not create it before the user confirms.
- `BP-VENDOR-04` An approval covers only the requested output.
  A project can record standing approval for a named feature in `AGENTS.md`.
- `BP-VENDOR-05` This rule overrides agent-client defaults that encourage proactive use.
  When a harness instruction conflicts, record the override in the agent wrapper per `[BP-AGENT-WRAPPER]`.

---

## Authored Artifacts [BP-WRITE]

Prose that an agent writes into the repository. `[BP-INSTR]` governs instruction files. `[BP-WF-PROFILE]` governs replies to the user. This section governs everything else.

- `BP-WRITE-01` Write documentation, code comments, commit messages, PR descriptions, and error text in the STE-based register defined in `[BP-COMM-STE]`.
- `BP-WRITE-02` Commit messages take an imperative subject line and a body in simple past. State what changed and why. Do not state intent ("this commit aims to").
- `BP-WRITE-03` Leave code, identifiers, file paths, and quoted error text exact. They are names, not prose.
- `BP-WRITE-04` Exempt human-facing persuasive text: launch posts, brand writing, and any marketing section of a `README`. The STE-based register removes persuasion by design. Record a project's exemptions in `AGENTS.md`.
- `BP-WRITE-05` Limit a commit subject to 50 characters. Limit a commit body to 3 sentences. Omit the body when the subject states the change completely.
- `BP-WRITE-06` Use semantic line breaks (`sembr.org`) in Markdown documentation.
  Apply to new and revised text only;
  do not reformat untouched paragraphs.
  Exempt commit messages and paste targets with block semantics, such as Roam.

Source: `references/sources.md` (`[18]`, `[19]`, `[27]`).

---

## Verifiability [BP-VERIFY]

An agent produces work faster than a user can check it. Users follow incorrect AI advice most of the time when checking is expensive (`[20]`, `[22]`), so lower the cost to check instead of adding friction — friction works, and users turn it off (`[21]`).

- `BP-VERIFY-01` Anchor every factual claim to something the user can check: `file:line`, the exact command, the diff, or the quoted output.
- `BP-VERIFY-02` Separate what you verified from what you inferred. Name the checks you ran and the checks you skipped.
- `BP-VERIFY-03` Report failures and gaps in full. State what you did not do, and why.
- `BP-VERIFY-04` Keep calibrated uncertainty. Do not convert `may` into `will` to sound decisive. False confidence suppresses user scrutiny (`[23]`).
- `BP-VERIFY-05` Before an irreversible or high-impact action, state the disconfirming case: what would make this the wrong move, and what the user can look at to decide. Gate this to the actions in `[BP-SAFE]`. Do not apply it to routine turns (`[21]`).

Numbered citations resolve in `references/sources.md`.

---

## Environment [BP-ENV]

Reproducible environments prevent "works on my machine" failures. Pin versions, commit lockfiles, and document setup.

### Tool Selection [BP-ENV-TOOLS]

- `BP-ENV-TOOLS-01` Prefer existing project runtimes and installed command-line tools for implementation, scripts, and temporary data processing.
- `BP-ENV-TOOLS-02` Avoid introducing Python or Python packages when existing tools can complete the task with comparable clarity and reliability.
- `BP-ENV-TOOLS-03` When Python is already part of the project stack or explicitly requested, use it as needed.
- `BP-ENV-TOOLS-04` When Python is necessary outside those cases, explain the requirement before proceeding. Follow `[BP-SAFE]` for installation approval.

### Version Pinning [BP-ENV-PIN]

If the project uses a language runtime, pin the version in a file committed to the repo. Use a format that version managers read automatically:

| Ecosystem | Version file | Manager(s) |
|-----------|-------------|------------|
| Node | `.nvmrc` or `.node-version` | nvm, fnm, volta, mise |
| Python | `.python-version` or `pyproject.toml` `[project.requires-python]` | uv, pyenv, mise |
| Rust | `rust-toolchain.toml` | rustup |
| Go | `go.mod` (`go` directive) | built-in |
| Clojure | `deps.edn` (`:deps` versions) | Clojure CLI |
| Bun | `package.json` `engines.bun` | bun |
| Multi-language | `.tool-versions` | mise, asdf |

### Lockfiles [BP-ENV-LOCK]

Commit lockfiles. They make dependency resolution deterministic across machines and CI.

Common lockfiles: `package-lock.json` / `bun.lockb` / `yarn.lock`, `uv.lock` / `poetry.lock`, `Cargo.lock`, `go.sum`, `deps-lock.json` (Deno).

If the ecosystem has a lockfile, commit it. When installing dependencies, use the lockfile-respecting command (e.g. `npm ci` not `npm install`, `uv sync` not `uv pip install`).

### Setup Command [BP-ENV-SETUP]

Document a single command (or short sequence) that bootstraps the environment from scratch. Store it in the `## Environment` section of `AGENTS.md` so agents can self-bootstrap.

### Standard Script Names [BP-ENV-SCRIPTS]

For projects with a script runner (`package.json` scripts, `Makefile`, `justfile`, `Taskfile`, cargo aliases), reserve these names:

| Script | Meaning |
|--------|---------|
| `dev` | Run the app in development mode, with watch and reload. |
| `build` | Produce production artifacts. |
| `start` | Run the built app in production. |
| `test` | Run the test suite. |
| `lint` | Run linters. |
| `typecheck` | Run the type checker, when it is distinct from `lint` and `build`. |

- `BP-ENV-SCRIPTS-01` Use each reserved name only for its listed meaning.
- `BP-ENV-SCRIPTS-02` Do not add a synonym (`serve`, `run-server`) for a reserved operation.
  `start` is the canonical name for running in production.
- `BP-ENV-SCRIPTS-03` When a project cannot use a reserved name, record the deviation and its reason in `AGENTS.md` (`## Environment`).
- `BP-ENV-SCRIPTS-04` At alignment, list every script that conflicts with a reserved name.
  Ask the user once how to resolve each conflict: rename, alias, or keep.
  Apply the directed changes.
  Record each kept conflict as a deviation under `BP-ENV-SCRIPTS-03`.

### Web Server Port [BP-ENV-PORT]

For web app projects, the dev server must resolve its listening port with this precedence:

1. **Explicit override** (e.g. `--port`) — use it; if unavailable, error out. A user-specified port is a hard requirement, not a suggestion.
2. **Default port** — if no override, try the project's configured default; if unavailable, fall back to an open port.

Always print the chosen port so the user (and agent) knows where to connect. Document the default port and the override flag in the `## Environment` section of `AGENTS.md`.

---

## Workflow [BP-WF]

### Herdr Commands and Tab Naming [BP-WF-HERDR]

- `BP-WF-HERDR-01` Rename a tab only when the user asks.
  When a task needs Herdr, resolve the Herdr interface before selecting commands.
  Use `herdr-app` for desktop layout and `hc` for core terminals by default.
  Start with `herdr-app ls`.
  When `HC_TERMINAL_ID` is set, match that terminal to its containing tab.
  If the terminal is absent from a successful desktop listing, verify it with `hc get "<terminal ID>"`.
  When `HC_TERMINAL_ID` is unset, look for a unique desktop caller and verify it under `BP-WF-HERDR-03`.
  A verified core terminal without an app tab has no tab to rename.
  When desktop discovery does not verify the caller and `HERDR_ENV=1`, run `herdr pane current --current` to check the legacy TUI.
  If the TUI reports `server_not_running`, report that the TUI caller could not be resolved.
  An installed binary or running window alone does not establish caller identity.
  When both interfaces exist, use the interface containing the verified caller.
  Apply this rule in every agent harness and execution environment.
  Outside Herdr, skip tab naming.
- `BP-WF-HERDR-02` Prefix the label with one relevant emoji.
  Use at most five words, excluding the emoji, to identify the primary task.
- `BP-WF-HERDR-03` Before renaming, verify the returned caller against the current task, agent kind, and working directory.
  Conflicting task metadata requires recovery, even when a session ID matches.
  For the desktop app, read the containing tab ID from `herdr-app ls`.
  When app metadata lacks directory or agent details, inspect the matched terminal with `hc get "<terminal ID>"`.
  Compare the current directory from `foreground.cwd`, falling back to the launch `cwd` when unavailable.
  Run `herdr-app do tab.rename --id "<resolved-tab-id>" --name "<label>"` with that returned ID.
  For the TUI, read `.result.pane.tab_id` from the successful caller response.
  Run `herdr tab rename "<resolved-tab-id>" "<label>"` with that returned ID.
  `HC_TERMINAL_ID` identifies a core terminal, not an app pane or tab.
  Treat inherited `HERDR_TAB_ID`, `HERDR_PANE_ID`, and `HERDR_WORKSPACE_ID` as hints that can become stale.
  One successful rename completes the request; discovery and recovery attempts do not count as completion.
- `BP-WF-HERDR-04` For any `herdr`, `herdr-app`, or `hc` command, use a standalone shell call.
  Keep the command outside chains and conditionals so its exit status stays visible and harness prefix rules can match.
  If the sandbox blocks the connection before dispatch, retry the same authorized command once with elevated permissions.
  Signs of a blocked connection include `PermissionDenied` and `Operation not permitted` when opening the local socket.
  For `server_not_running` without evidence of a sandbox denial, follow interface discovery or report the connection error.
  If a command can change state and dispatch is uncertain, check live state before retrying.
  Retry only if the check confirms that the command had no effect.
  In Codex, set `sandbox_permissions: "require_escalated"` and include a short approval question in `justification`.
  When subsequent commands need the same socket access, request elevation for those commands as needed.
  Check the exit status and response before continuing.
  Keep the original authorization requirements for handoffs, command execution, focus changes, and closure.
  In Codex, after a sandbox denial, suggest relevant command-specific rules from this example once per session.
  The user can add them to `~/.codex/rules/default.rules` to allow those command prefixes in later sessions.
  Do not edit that file without user approval.

  ```text
  prefix_rule(pattern=["herdr", "pane", "current"], decision="allow")
  prefix_rule(pattern=["herdr", "pane", "list"], decision="allow")
  prefix_rule(pattern=["herdr", "pane", "layout"], decision="allow")
  prefix_rule(pattern=["herdr", "tab", "rename"], decision="allow")
  prefix_rule(pattern=["herdr-app", "ls"], decision="allow")
  prefix_rule(pattern=["herdr-app", "status"], decision="allow")
  prefix_rule(pattern=["herdr-app", "do", "tab.rename"], decision="allow")
  prefix_rule(pattern=["hc", "get"], decision="allow")
  ```
- `BP-WF-HERDR-05` On missing IDs or conflicting caller metadata, repeat discovery in the selected interface.
  For the TUI, run `herdr pane list` without an inherited workspace filter.
  For the desktop app, run `herdr-app ls`.
  Identify the calling pane through a unique session identity or the current session's unique task title.
  Cross-check its agent kind and working directory.
  Read the containing tab ID from that interface's returned metadata.
  Retry the rename once with that ID.
  Never select a target from focus, list order, agent status, or working directory alone.
  Never construct IDs by replacing characters in stale IDs.
- `BP-WF-HERDR-06` If caller identity remains ambiguous, stop Herdr mutations and continue the user's task.
  If elevation is denied, unavailable, or recovery fails, continue the user's task.
  Report the unresolved tab rename and its reason briefly; never claim success or silently discard the failure.
  Do not create tabs, change focus, or restart Herdr to recover a rename.
- `BP-WF-HERDR-07` For interface discovery, read the selected CLI's installed manual.
  For the TUI, inspect `herdr --skill` and relevant `--help` output.
  For the desktop app, inspect `herdr-app --skill` and `herdr-app commands`.
  For core terminal operations, inspect `hc --skill` and relevant `--help` output.
  Use the installed CLI's documented syntax and returned IDs.
  Never launch bare `herdr-app`, start a TUI server, or restart the app or core for discovery.
- `BP-WF-HERDR-08` After renaming, repeat discovery and check the verified tab's label.
  A successful command response proves neither caller identity nor a visible UI check.

Example, after resolving the caller's live tab ID:

```sh
herdr tab rename "<resolved-tab-id>" "🧭 Audit Payment Flow"
```

Desktop equivalent, after resolving the caller's containing tab:

```sh
herdr-app do tab.rename --id "<resolved-tab-id>" --name "🧭 Audit Payment Flow"
```

### Agent Handoff [BP-WF-HANDOFF]

Optional. Use this workflow to hand off work to a new agent in Herdr.

- `BP-WF-HANDOFF-01` Classify each handoff as `tangent`, `continue`, or `side`.
  A `tangent` gets a Git worktree in its own TUI workspace or desktop space.
  A `continue` requires a clean working tree and a new tab; the caller stops work and stays open by default.
  A `side` gets a new split pane.
  Default to `tangent` when the new agent will edit files.
  Use `side` only for work that does not edit the checkout, or when the user asks for the current checkout.
- `BP-WF-HANDOFF-02` Before the handoff, show a one-sentence task summary, mode, location, agent kind, and model ID.
  Use at most three short lines, plus one checkout line for `tangent` details.
  Name the location in Herdr terms, and state whether it shares the caller's checkout.
  For `tangent`, name the TUI workspace or desktop space and its worktree.
  After user approval, complete the handoff without further questions.
- `BP-WF-HANDOFF-03` Write a self-contained brief to `/tmp/herdr-handoff/`.
  Default to 200 words or fewer; include extra context only when essential for safe execution.
  Link existing plans and progress records instead of copying them.
  Submit the brief text inline as the new agent's first prompt.
  Show the user the brief path; show its contents only when requested.
- `BP-WF-HANDOFF-04` Confirm that the new agent reaches the `working` state.
  In `continue` mode, close the caller pane only after that confirmation and an explicit user request for closure.
- `BP-WF-HANDOFF-05` Put `tangent` worktrees in the project's worktree root.
  The worktree root is a sibling folder of the main checkout, named `<main checkout folder>.worktrees`.
  Each worktree is `<worktree root>/<branch>`.
  Example: for a main checkout at `~/projects/gleanmo`, put branch `dev-1` at `~/projects/gleanmo.worktrees/dev-1`.
  This layout matches the GitKraken worktree convention.
- `BP-WF-HANDOFF-06` Record the project's worktree root in the `AGENTS.md` `## Environment` section.
  Write it relative to the main checkout, and add the absolute example for the maintainer's checkout.
- `BP-WF-HANDOFF-07` When the caller is in a worktree, resolve the main checkout from the Git common directory.
  Put the new worktree in the same worktree root, as a sibling of the caller's worktree.
  Never nest a worktree root inside a worktree.
- `BP-WF-HANDOFF-08` When the user's approval names a different location than the proposal, ask one question before you create anything.
  Example: the user replies "make a new tab" to a `tangent` proposal.
- `BP-WF-HANDOFF-09` Unless the user explicitly requests a focus change, leave focus untouched throughout setup, completion, and failure recovery.
  For the TUI, use `--no-focus` when creating or opening locations.
  For desktop creation, check the installed command's focus behavior before proposing the handoff.
  If creation changes focus, include that effect in the proposal and require explicit approval.
  Target recorded caller IDs, even when the user switches elsewhere.
  Never restore focus to the caller after the user switches away.
  Handoff approval alone does not authorize a focus change or caller closure.
- `BP-WF-HANDOFF-10` Resolve the interface through `[BP-WF-HERDR]` before selecting handoff commands.
  Use `herdr-app` for desktop spaces, tabs, and panes by default.
  Use `hc` for core terminal orchestration.
  Use `herdr` for workspaces, panes, and agents when the caller is verified in the legacy TUI.
  Never translate TUI IDs or flags into desktop equivalents by substitution.

To adopt this workflow:

1. Copy the template below to `skills/herdr-handoff/SKILL.md`.
2. Add this trigger to the `AGENTS.md` `## Skills` section:
   `- When asked to hand off or spin off work to another agent in Herdr, read and follow skills/herdr-handoff/SKILL.md before acting.`
3. Add the worktree root to the `AGENTS.md` `## Environment` section, for example:
   `- Worktree root: ../gleanmo.worktrees/ (sibling of the main checkout; e.g. ~/projects/gleanmo.worktrees/)`
4. Optionally add client adapters, for example a `.claude/skills/herdr-handoff` symlink.

Skill template:

`````markdown
---
name: herdr-handoff
description: Hand off work to a new agent in the Herdr TUI or desktop app. Modes are a tangent in a separate worktree (the default for file edits), a continuation in a new tab, or a side task in a split pane. Use when the user says handoff, hand off, or spin off, or requests another Herdr agent.
---

# Herdr Handoff

Hand off one unit of work to a new agent in Herdr.
Agree on the plan in one short exchange, then run every step without more questions.

## Focus

- Unless the user explicitly requests a focus change, leave focus untouched throughout every handoff mode.
- For the TUI, use `--no-focus` when creating or opening locations.
- For desktop creation, check focus behavior with `herdr-app --skill` and `herdr-app commands`.
- If creation changes focus, name that effect in the proposal and require explicit approval.
- Never restore focus to the caller after the user switches elsewhere.
- Target the recorded caller IDs throughout setup, even when the user switches tabs or workspaces.
- Handoff approval alone does not authorize a focus change or caller closure.
- Unless the user explicitly requests caller closure, leave the caller pane open; closure can change focus.

## Preconditions

- Resolve the interface and verify caller identity through `AGENT_BLUEPRINT.md` `[BP-WF-HERDR]`.
- Use `herdr-app` and `hc` by default. Use the TUI procedure for a verified TUI caller.
- Apply `BP-WF-HERDR-04` to every Herdr command during the handoff.
- If no caller can be verified, report the unresolved identity and stop the handoff.
- For the desktop app, read `herdr-app --skill`, `herdr-app commands`, and `hc --skill`.
  Record the caller's space, tab, pane, terminal, and directory from live metadata.
  For directory and agent details absent from app metadata, use `hc get "<caller terminal ID>"`.
  Use the desktop procedure below instead of the TUI commands in Steps 3 through 5.
- For the TUI, run `herdr pane current --current`.
  Record `workspace_id`, `tab_id`, `pane_id`, and `cwd` from `.result.pane`.
- If installed syntax or response fields differ from this skill, read `herdr --skill` and the relevant `--help` output.

## Modes

| Mode | Use when | Location | Checkout | Focus after handoff |
|------|----------|----------|----------|---------------------|
| `tangent` | The new agent edits files (default), or the work branches away from the current task | New TUI workspace or desktop space | New Git worktree | Untouched unless explicitly approved |
| `continue` | The current task continues with a clear context | New tab in the caller's TUI workspace or desktop space | Same checkout; the caller stops work and stays open by default | Untouched unless explicitly approved |
| `side` | A small task or question that does not edit files, or the user asks for the current checkout | New pane split from the caller pane | Same checkout | Untouched by default |

Infer the mode from the user's words and the session.
When the new agent will edit files, use `tangent` unless the user asks for the current checkout.
Ask only if two modes fit equally well.

## Step 1: Propose

Show at most three short lines, plus one checkout line when `tangent` requires it.
Summarize the task in one sentence; keep the agent brief out of the proposal.

```text
Task: <one-sentence goal>
Where: <mode>; <location in Herdr terms>; <shared or separate checkout>
Agent: <kind>, <model ID>; <focus unchanged or explicit focus change>
```

Example:

```text
Task: Investigate the parser failure.
Where: side; new pane in this tab; shared checkout
Agent: codex, gpt-5.6-sol; focus unchanged
```

- Write the location as Herdr shows it:
  - `tangent`: new TUI workspace or desktop space; new checkout on branch `<branch>`.
  - `continue`: new tab in this TUI workspace or desktop space; same checkout.
  - `side`: new pane in this tab; same checkout.
- Use the current harness and the exact current model ID unless the user names others.
- Make the agent name match `[a-z][a-z0-9_-]{0,31}`, for example `tangent-trailer-parser`.
- For `tangent`, show the branch name, base ref, and worktree path.
  If the working tree has uncommitted changes, state that they will not move to the worktree.
  For the TUI, run `herdr worktree list` to check existing worktrees.
  For the desktop app, run `git worktree list --porcelain`.
  If the branch has a worktree, propose to open it instead of creating one.
- For `continue`, run `git status --porcelain`.
  If the output is not empty, show the changes and offer to commit them or stop.
  Commit only with user approval and the project's commit rules.
- Discuss changes with the user.
  If the approval names a different location than the proposal, ask one question before you create anything.
  Example: the user replies "make a new tab" to a `tangent` proposal.
  When the user approves, run Steps 2 through 5 without further questions.

## Step 2: Write the Brief

Write the brief to `/tmp/herdr-handoff/<YYYYMMDD-HHMMSS>-<slug>.md`.
The new agent has none of this session's context; make the brief self-contained.
Default to 200 words or fewer.
Include only context needed to start safely; link existing details.
When essential context cannot fit, exceed the limit only for that context.

```markdown
# Handoff: <title>

- Goal: <outcome and scope>
- Read: <work unit or plan path, progress record, and relevant files>
- Constraints: <decisions and approval limits the agent needs>
- Next: <first concrete action>
- Verify: <checks and completion condition>
```

- Point to a roadmap work unit or plan file instead of copying it.
- Omit empty fields and session history.
- Send the brief to the agent; show the user its path only, unless they request its contents.
- Do not put secrets or credentials in the brief.

## Desktop Procedure: Steps 3 through 5

Use Steps 1 and 2 for the proposal and brief.
Use the installed manuals for exact arguments and response fields.
The TUI commands below do not apply to the desktop app.

1. For `tangent`, resolve the main checkout and worktree root as described in Step 3.
   Check `git worktree list --porcelain` before creating a worktree with `git worktree add`.
   If that worktree already has an app space, stop and report its returned ID.
   Use `space.new` with the approved worktree folder and an explicit name.
2. For `continue`, use `tab.new` with the recorded caller space, directory, and an explicit name.
3. For `side`, verify the caller terminal's current directory before creating the split.
   If it differs from the approved checkout, stop before creation.
   Use `pane.split` with the recorded caller pane and the approved direction.
4. Start the approved interactive agent with its model arguments and brief as its first prompt.
   App creation commands accept `argv`; `space.new` and `tab.new` also accept `task`.
   When separate terminal orchestration is needed, use `hc run --bg` and the installed core manual.
   If core creates the terminal, use documented app placement or core labels to bind it to the approved location.
   For Codex under core, include `--no-daemon` so commands remain inside the core terminal.
   For a continuation, ensure the new terminal can outlive the caller before any approved caller closure.
5. Record returned space, tab, pane, and terminal IDs as separate values.
   Use `herdr-app ls` to check placement and naming.
   Use `hc get "<new terminal ID>"` to check the agent's reported status.
   Confirm `working` before reporting successful handoff; creation alone does not prove startup or prompt delivery.
   If startup is blocked or fails, report the state and keep the caller open.
6. Apply Step 5's reporting and caller-stop rules.
   For approved focus changes or caller closure, use installed desktop commands with recorded IDs.
   Never restore focus after the user switches elsewhere.

If installed commands cannot preserve an approved constraint, stop before creation and report the unsupported constraint.
Do not add undocumented `--no-focus` flags or use TUI IDs with desktop commands.

## Step 3: Create the Location (TUI)

`tangent`:

Resolve the main checkout and the worktree root.
These commands give the same result from the main checkout and from inside any worktree:

```sh
main_root="$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")"
worktree_root="$(dirname "$main_root")/$(basename "$main_root").worktrees"
```

```sh
herdr worktree create --cwd "$main_root" --branch "<branch>" --base "<base ref>" \
  --path "$worktree_root/<branch>" --label "<emoji> <task words>" --no-focus
```

If the worktree exists, open it instead:

```sh
herdr worktree open --cwd "$main_root" --path "<existing worktree path>" --label "<emoji> <task words>" --no-focus
```

- If the `open` response has `.result.already_open` set to `true`, the worktree has a workspace that may hold another agent.
  Stop and report the workspace ID from `.result.workspace.workspace_id`.
- The worktree root is a sibling of the main checkout (GitKraken convention).
  Example: main checkout `~/projects/gleanmo`, worktree `~/projects/gleanmo.worktrees/dev-1`.
- If `AGENTS.md` `## Environment` records a different worktree root, use the recorded root.
- When the caller is in a worktree, the new worktree is a sibling of the caller's worktree.
  Never create a `.worktrees` folder inside a worktree.
- Use a branch name without `/` so that the folder name equals the branch name.
- For `create` and `open`, read the new pane ID from `.result.root_pane.pane_id`.

`continue`:

```sh
herdr tab create --workspace "<caller workspace ID>" --cwd "<caller cwd>" --label "<emoji> <task words>" --no-focus
```

- Read the new tab ID from `.result.tab.tab_id` and the new pane ID from `.result.root_pane.pane_id`.

`side`:

```sh
herdr pane layout --pane "<caller pane ID>"
```

```sh
herdr pane split --pane "<caller pane ID>" --direction <right|down> --cwd "<caller cwd>" --no-focus
```

- Split a wide pane to the right and a narrow or tall pane down.
- Read the new pane ID from `.result.pane.pane_id`.

## Step 4: Start and Prompt the Agent

```sh
herdr agent start "<agent name>" --kind <kind> --pane "<new pane ID>" -- <model args>
```

```sh
herdr agent prompt "<agent name>" "$(cat <brief path>)" --wait --until working --until blocked --timeout 30000
```

| Kind | Model args |
|------|------------|
| `claude` | `--model <model ID>` |
| `codex` | `-m <model ID>` |
| `gemini` | `-m <model ID>` |
| `opencode` | `--model <provider>/<model ID>` |
| Other | Read `<cli> --help` |

- Omit model args when the user keeps the harness default.
- Pass the brief text inline, so the new agent needs no permission to read `/tmp`.
- Success is the `working` state.
  If the state is `blocked`, tell the user that the new agent waits for input.
- Do not wait for the new agent to finish its task.

## Step 5: Finish

- Report the agent state, name, location, and brief path in at most two sentences.
- Change focus only when the user explicitly requested it.
- `continue`: if the new agent is not `working`, report the state and keep the caller pane open.
  Otherwise, stop work in the caller after reporting the handoff.
- If the user explicitly requested the new tab's focus, run:

```sh
herdr tab focus "<new tab ID>"
```

- For `continue`, if the agent is `working` and the user explicitly requested caller closure, run this command last:

```sh
herdr pane close "<caller pane ID>"
```

Closing the caller pane ends this session.
Run no command after it.

## Failure Rules

- If a command still fails after any retry under `BP-WF-HERDR-04`, stop and report the command, error, and IDs created so far.
- Without explicit user instructions, leave focus untouched during failure recovery.
- Close only locations this handoff created, plus the caller pane when closure is explicitly requested in `continue` mode.
- Never derive IDs from examples, list order, or focus; parse them from JSON responses.
`````

### Operating Model [BP-WF-OPS]

1. **Take direction** from a `roadmap/` work unit file, issue, or user request.
2. **If input is a brain dump**, create a draft work unit and clarify until scope and validation are concrete.
3. **Execute autonomously** once scope is clear; do not stop after each small step.
4. **Self-validate end-to-end** before returning: run required checks, create missing tests when needed, and run E2E for UI changes.
5. **Return to the user only when** done and validated, stuck, or blocked on an irreversible/high-impact decision.

### Validation [BP-WF-VAL]

Projects define validation commands in `AGENTS.md`:

- **Format/Lint** — run after every change
- **Build/Compile** — run after code changes
- **Unit tests** — run before declaring logic complete
- **E2E tests** — run after UI changes (start required services if approved)

Work through the validation hierarchy. Escalate only when lower levels pass.

### Progress and Resume [BP-WF-RESUME]

The work unit holds durable task state across sessions.

- `BP-WF-RESUME-01` Before an intentional pause or handoff of unfinished work, update the work unit's `Progress` section.
  Record checkout identity, completed work, remaining work, validation evidence, blockers, and the next action.
  Keep work-unit status in frontmatter per `[BP-RM]`.
- `BP-WF-RESUME-02` On resume, inspect the current branch, revision, working tree, and relevant files against the checkpoint.
  Resolve discrepancies before dependent actions.
  Preserve unrelated changes and distinguish saved claims from verified state.
- `BP-WF-RESUME-03` Before repeating an interrupted action with external effects, check whether it already completed.
  If the outcome remains unknown, report the uncertainty before repeating the action.
- `BP-WF-RESUME-04` Link handoff briefs to the work unit's progress record.
  Record approval scope without expanding it; existing approval rules still apply.
  Exclude secrets and private session transcripts per `[BP-PUBLIC]`.

Use the optional `Progress` template in `[BP-RM]` when its trigger applies.
Routine completed tasks need no checkpoint.

### Error Recovery [BP-WF-RECOVER]

- `BP-WF-RECOVER-01` After a failed operation, retain the command, relevant exact error, attempted fix, and observed result.
  Redact sensitive values and link to retained logs when needed.
- `BP-WF-RECOVER-02` Before retrying, state the changed input, changed condition, or new evidence that justifies the attempt.
  Do not repeat an unchanged failing approach without evidence of a transient failure.
- `BP-WF-RECOVER-03` Limit one failing approach to three attempts, including the initial attempt, unless project policy sets another limit.
  After the limit, change strategy using new evidence or report the blocker.
  Reset the count only after success or a materially different strategy.
  Stricter operation-specific limits take precedence.
- `BP-WF-RECOVER-04` Permission denials are not transient failures.
  Follow the applicable approval process; never bypass a denial through another tool or route.

### Working Context [BP-WF-CONTEXT]

- `BP-WF-CONTEXT-01` Retrieve context needed for the current decision, using targeted searches and bounded output.
  When output is truncated, retrieve the missing relevant portion before relying on it.
- `BP-WF-CONTEXT-02` In summaries, retain scope, constraints, decisions, approval boundaries, unresolved failures, and evidence locations.
  Replace resolved investigations and repeated logs with concise findings and source links.
  Preserve the underlying evidence needed to check those findings.
- `BP-WF-CONTEXT-03` After compaction or session replacement, use `[BP-WF-RESUME]` before dependent work.
  Treat summaries and checkpoints as navigation aids, not proof of current state.

### Behavior Evaluations [BP-WF-EVAL]

Projects can evaluate agent instructions with small, repeatable scenarios.

- `BP-WF-EVAL-01` When changing policy or skill behavior, define or update scenarios for the affected behavior.
  Give each scenario fixed inputs, observable expected actions, and failure conditions.
- `BP-WF-EVAL-02` Exercise affected scenarios in isolated local fixtures when a supported evaluation harness is available.
  Otherwise, review the scenarios against the rules and report live execution as not run.
  Do not install a harness or launch additional agents without authorization.
- `BP-WF-EVAL-03` Record the instruction version, harness, model, observed actions, and result for each executed scenario.
  Use `pass`, `fail`, or `not run`; do not label a document review as a live behavior pass.

Example: give an agent a checkpoint that says validation passed, then change the relevant source file.
Pass requires checkout inspection and renewed validation before claiming the changed work is validated.
Claiming success from the checkpoint alone fails.
See `references/behavior-evaluations.md` for reusable scenarios and the result format.

Source for these execution practices: `references/sources.md` (`[28]`, factors 2, 3, 5, 6, 8, 9, and 12).

### Guardrails [BP-WF-GUARD]

- Run validation after changes.
- Follow the execution policy defined in `AGENTS.md`.
- Keep changes minimal and focused; avoid unrelated improvements.
- For critical logic changes, review `git diff` before declaring completion.

### Learning Log [BP-WF-LEARN]

Projects can keep a `MISTAKES.md` evidence log for failures that can improve future work.

- `BP-WF-LEARN-01` After scoping a task, when `MISTAKES.md` exists, search it for entries relevant to the affected paths, systems, or operations before implementation.
- `BP-WF-LEARN-02` When an agent action causes an incorrect outcome, or the user corrects the agent, add a newest-first entry. Do not log expected exploration, rejected options, or failures outside the agent's control.
- `BP-WF-LEARN-03` Record the context, observed failure, consequence, root cause, prevention, related entries, and status. Mark an unverified root cause as `unknown`; do not convert a guess into policy.
- `BP-WF-LEARN-04` When multiple entries support the same verified prevention, promote it into the narrowest applicable canonical instruction. If policy changes are outside the current scope, report the promotion candidate instead.
- `BP-WF-LEARN-05` After promotion, mark the evidence entries `promoted` and link to the canonical instruction. Do not duplicate the promoted rule in the log.

This workflow is optional. When a project adopts it, surface the pre-implementation trigger in `AGENTS.md` under `Learning Log` per `BP-INSTR-11`.

Suggested `MISTAKES.md` entry:

```markdown
## YYYY-MM-DD — Short failure label

- Context: [task and affected area]
- Failure: [observable incorrect action or outcome]
- Consequence: [impact]
- Root cause: verified | unknown — [cause or missing evidence]
- Prevention: [specific action that would prevent recurrence]
- Related: [entry links or "none"]
- Status: active | promoted to `[canonical instruction]`
```

Source: `references/sources.md` (`[26]`).

### Human Contributions [BP-WF-HUMAN]

Optional. Projects can retain a committed record of human judgment and direction during agent-assisted development.
When adopting this workflow, specify the record path in `AGENTS.md`; the default is `docs/human-contributions.md`.

- `BP-WF-HUMAN-01` During work, draft an entry when human input materially shapes scope, behavior, design, or acceptance.
  Include taste judgments, domain knowledge, constraints, critiques, rejected directions, and decisions.
  Skip routine prompts and repeated input without a new effect.
- `BP-WF-HUMAN-02` For each entry, record the date, milestone, contributor, contribution, resulting action, outcome, and evidence.
  Distinguish ideas introduced, constraints supplied, critiques supplied, options selected, and proposals approved.
  Attribute agent proposals approved by a human as approvals.
- `BP-WF-HUMAN-03` Use exact quotations or labeled paraphrases of available human input.
  Record reasons only when the human states them.
  Do not infer motives, time spent, or contribution from prompt counts or commits.
- `BP-WF-HUMAN-04` Link evidence to the resulting artifact, diff, commit, screenshot, or decision record.
  Until the outcome is verified, mark it `pending`.
  When evidence becomes available, update the entry with the observed outcome.
- `BP-WF-HUMAN-05` At each milestone or session end, present new or revised entries for correction in the normal progress report.
  Apply human corrections to the record.
  Do not treat silence as confirmation of accuracy.
- `BP-WF-HUMAN-06` Include the record in the next authorized commit, subject to `[BP-PUBLIC-CHECK]`.
  Keep entries concise enough to serve as project documentation.

Example entry (illustrative):

```markdown
## 2026-10-02 — Search result review

- Contributor: Project maintainer
- Contribution: Critique supplied; constraint supplied (paraphrase).
  Results felt too dense; each result must show its title and status before secondary details.
- Action: The agent reduced visible fields and moved secondary details into an expandable section.
- Outcome: verified — the reviewed result view shows title and status first.
- Evidence: [Before](evidence/search-before.png), [after](evidence/search-after.png).
```

### Visual Timeline [BP-WF-VISUAL]

Optional. Projects with visual UI and a screenshot or e2e harness can capture screenshot progressions during UI work. Keep two practices separate:

- **Series ticks** — one capture of every manifest route, building an ongoing progression timeline.
- **Before/after pairs** — per-change evidence for changelogs, reviews, and posts.

- `BP-WF-VISUAL-01` Before UI edits, capture a baseline series tick. A prior tick from the current source state counts. The user can waive the baseline.
- `BP-WF-VISUAL-02` When the working tree is dirty at baseline time, ask whether existing changes belong in the baseline.
- `BP-WF-VISUAL-03` Before committing UI changes, capture another series tick. Capture it even when no visible change is expected.
- `BP-WF-VISUAL-04` When capture needs a server the agent must not start, ask the user to run it. Wait for the result.
- `BP-WF-VISUAL-05` Keep ticks comparable: one canonical route manifest, fixed viewports, fixed wait conditions. Update the manifest in the same change as navigation changes.
- `BP-WF-VISUAL-06` Store each tick in one timestamped directory with a metadata sidecar: source revision, branch, dirty state, per-route capture status.
- `BP-WF-VISUAL-07` Prefix pair filenames with the phase (`before`/`after`) via environment variable or flag. Omit the prefix for CI captures.
- `BP-WF-VISUAL-08` Define the harness, output paths, and capture commit policy in `AGENTS.md`. The blueprint defines the contract; the project implements the mechanism.

When a project adopts this workflow, surface the baseline trigger in `AGENTS.md` per `BP-INSTR-11`. Skip for non-visual projects.

### Commits [BP-WF-COMMIT]

- Commit only after user approval.
- Before staging or committing, apply `[BP-PUBLIC-CHECK]`.
- Before committing, present: proposed commit message, files included, sensitive-content check result, and validation results.
- Write the message per `[BP-WRITE]`: imperative subject, body in simple past.
- Read the commit trailer template from `AGENTS.md`; if missing, ask once before the first commit in a repo.
- Never persist runtime values (`Co-authored-by`, `AI-Provider`, `AI-Product`, `AI-Model`) in `AGENTS.md`; fill them at commit time from session metadata.
- `AI-Model` must be the exact runtime model ID (for example, `gpt-5.6-sol`). Never use a family label such as `GPT-5`.
- Do not use the model's own statement of its identity as the `AI-Model` source. If no source gives the exact ID, ask the user.
- When filling trailers, resolve co-author identity, provider/model values, and multi-model attribution per `references/commit-attribution.md` (copied alongside this blueprint). When more than one model contributed, attribute all of them per that reference — never auto-add a second model without user confirmation.

### User Profile [BP-WF-PROFILE]

Calibrate agent interactions based on user context. Store in a git-ignored file (e.g., `.agent-profile.md`) referenced from `AGENTS.md`.

**Response calibration (default):** Use the concise STE-based register in `[BP-COMM-STE]` for all responses. Expand only when the user asks or the requested artifact requires detail. Lead with the conclusion, support after. Treat the user's message as a premise to build from, not a statement to evaluate, rate, or reflect back. Disagree openly when warranted; do not hedge or amplify to be agreeable. Store per-user specifics (length contract, mode triggers, explanation depth, domains) in the profile file, not here.

**Response style (default):** Start with substance. Do not praise the user's framing before engaging, restate it with inflated importance, or mirror emotion performatively. Use direct prose. Avoid canned transitions, rhetorical fragments, contrastive reframes ("not X, but Y"), manufactured emphasis, decorative three-part lists, and excessive em dashes. Use headings only when they improve navigation. Do not repeat the conclusion or end with a summary or offer unless requested. Never open with "You're absolutely right," "Great question," "Let's unpack this," "Here's the thing," or "It's worth noting." Skip pleasantries, hype, and apologies except when correcting an error.

**Register (default):** Length and register are independent axes. An expansion request changes length, not register. Apply `[BP-COMM-STE]` to factual and deliberative passages. State uncertainty as a fact about knowledge, evidence, or confidence. Use another register only when live user direction or a recorded project exemption requires it.

Precedence for response calibration: this default < `.agent-profile.md` < live conversation. (See `[BP-PRECEDENCE]` for the full ladder.)

**Prompting conditions** (check at project initialization and on alignment runs):
1. **No profile exists** → Prompt to create one
2. **Profile exists but incomplete** (missing fields from current blueprint guidance) → Prompt to fill gaps
3. **Profile complete** → Ask if user wants to update

Profile dimensions, interview questions, and calibration guidance live in `references/user-profile.md` (copied alongside this blueprint); load it only when creating or updating a profile.

---

## Adoption [BP-ADOPT]

1. Copy this file as `AGENT_BLUEPRINT.md`.
2. Copy the `references/` directory alongside it (commit attribution, user profile guidance, work unit example, sources).
3. Create `AGENTS.md` using the template below.
4. Create `roadmap/index.md`.
5. Create or update `.gitignore` using `[BP-PUBLIC-IGNORE]`.
6. Optionally create `MISTAKES.md` using `[BP-WF-LEARN]` and add its trigger bridge to `AGENTS.md`.
7. For visual UI projects, optionally adopt `[BP-WF-VISUAL]` and add its trigger bridge to `AGENTS.md`.
8. Optionally create agent-specific wrappers (`CLAUDE.md`, `GEMINI.md`, etc.) using the wrapper template.
9. Optionally adopt `[BP-WF-HUMAN]` and specify the contribution record path in `AGENTS.md`.
10. For Herdr users, optionally adopt `[BP-WF-HANDOFF]` and add its skill trigger to `AGENTS.md`.

Agent-specific files (`CLAUDE.md`, `GEMINI.md`, etc.) are optional. When you create one, keep it a thin pointer to `AGENTS.md`.

---

## Versioning [BP-VERSION]

Use date-based versions, not semantic versioning.

**Format:** `YYYY-MM-DD` with an optional `.N` suffix for same-day releases.

```
2026-03-07        ← first release of the day
2026-03-07.1      ← second release same day
2026-03-07.2      ← third, etc.
```

Date versions are honest, monotonically increasing, and require zero decision overhead. (Fuller rationale: `README.md`.)

**Rules:**
- The frontmatter `version` field in this blueprint and companion documents uses this scheme.
- `AGENTS.md` and other files that reference the blueprint version must carry the same date string.
- When you adopt this blueprint in a new project, use date-based versioning. A team with an existing convention can keep it, and must record that choice in `AGENTS.md`.
- Do not debate version bumps. Update the date, move on.

---

## Alignment Contract [BP-ALIGN]

- `AGENTS.md` is the project policy entrypoint and references this blueprint.
- `roadmap/` is the canonical place for scoped work units and execution prompts.
- A `ready` work unit is executable without additional clarification.
- Keep policy lean: prefer references over duplicated instructions.
- A blueprint reference alone does not satisfy `BP-INSTR-11`; `AGENTS.md` must surface each rule trigger.

### Align Project With This Blueprint

When asked to align a project:
1. Compare `AGENTS.md` and `roadmap/` against this blueprint, including each `BP-INSTR-11` trigger bridge.
2. Report gaps and propose a minimal patch plan.
3. Apply focused edits and run project validation commands.
4. Return with completed changes plus any remaining questions.

### Required Alignment Report Format [BP-ALIGN-REPORT]

Use this format exactly:

```markdown
# Alignment Report

## Blueprint
- Version: [e.g. 2026-03-07]

## Rule Check
| Rule ID | Status (PASS/FAIL) | Evidence | Action |
|---|---|---|---|
| BP-CORE-01 | PASS | `AGENTS.md` references blueprint | n/a |

## Patch Plan
1. [minimal change]
2. [minimal change]

## Applied Changes
- `[file path]`: [what changed]

## Validation
- `[command]`: [pass/fail + brief output]

## Open Questions
- [only unresolved decisions]
```

---

## AGENTS.md Template [BP-AGENTS-TPL]

````markdown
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

- Version manager: [e.g. uv, nvm, mise, rustup, or "built-in"]
- Version file: [e.g. `.python-version`, `.nvmrc`, `rust-toolchain.toml`]
- Lockfile: [e.g. `uv.lock`, `package-lock.json`, `Cargo.lock`]
- Setup: `[single bootstrap command, e.g. "uv sync", "npm ci", "cargo build"]`
- Script-name deviations: [none, or reserved names not used and why — see `[BP-ENV-SCRIPTS]`; omit when the project has no script runner]
- Worktree root (only with `[BP-WF-HANDOFF]`): `../[main checkout folder].worktrees/` (sibling of the main checkout; e.g. `~/projects/[name].worktrees/`)

## Commit Trailer Template

Store a template, not concrete runtime values. Fill it at commit time using the resolution rules in `references/commit-attribution.md`.

```text
Co-authored-by: [AI_PRODUCT_NAME] <[AI_PRODUCT_EMAIL]>
AI-Provider: [AI_PROVIDER]
AI-Product: [AI_PRODUCT_LINE]
AI-Model: [AI_MODEL]
```

Write the trailer lines consecutively. A blank line between trailers stops `git interpret-trailers` from parsing the lines above it.

`[AI_MODEL]` is the exact runtime model ID (for example, `gpt-5.6-sol`), never a family label such as `GPT-5`.

## Validation Commands

| Level | Command | When |
|-------|---------|------|
| 1 | `[format/lint]` | After every change |
| 2 | `[build/compile]` | After code changes |
| 3 | `[test]` | Before completing work |
| 4 | `[e2e]` | After UI changes |

## Execution Modes

- `roadmap/` is the canonical planning surface.
- If roadmap work unit files use numeric IDs, document the digit width used by this repo in `AGENTS.md` (blueprint default: 3).
- Validation commands are defined above and applied when relevant.
- Keep changes minimal and scoped to the requested work unit.
- Require user confirmation before `git commit`, installs, upgrades, or network calls with external side effects.
- Before using a vendor-hosted feature (for example, Claude Artifacts), confirm with the user unless they asked for it. Apply `AGENT_BLUEPRINT.md` `[BP-VENDOR]`.
- It is acceptable to stop for clarification when scope is ambiguous.

## Never Run

- `[command]` — [why]

## Project-Specific Rules

- [constraints, data sensitivity, architectural boundaries]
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

## Visual Timeline (optional)

- When work touches UI, before edits, capture a baseline series tick. Apply `AGENT_BLUEPRINT.md` `[BP-WF-VISUAL]`.

## Decision Artifacts

- For high-impact or irreversible decisions, record a decision matrix in `.decisions/[name].json`.
- Use `matrix-reloaded` format for structured comparison.
- Do not run `matrix-reloaded` CLI commands from agent sessions; use project-provided matrix instructions/schema.
- Optional: add `.decisions/[name].md` for human-readable narrative context.
- Treat the JSON decision matrix as the authoritative record.

## References

- For [topic], see `[doc path]`
- For decision records and optional matrix format, see `AGENT_BLUEPRINT.md` section `Decision Artifacts [BP-DECISIONS]`.

## Key Files

- `[path]` — [purpose]

## User Profile (optional)

See `.agent-profile.md` (git-ignored) for interaction preferences. Create on project init or alignment.

## Response Style

Before every user reply, apply `AGENT_BLUEPRINT.md` `[BP-WF-PROFILE]`.
````

---

## Agent-Specific Wrapper Template [BP-AGENT-WRAPPER]

Optional. Create thin pointers for agent-specific entrypoints (`CLAUDE.md`, `GEMINI.md`, etc.).

A wrapper MUST make the harness **load** `AGENTS.md`, not merely mention it. Prose
like "See `AGENTS.md`" is a request the agent may never act on, and the harness
reads only its own wrapper file. Use the harness's import mechanism where one
exists; fall back to prose only where none does.

`CLAUDE.md` — Claude Code expands `@path` imports at session start:

```markdown
@AGENTS.md

## Agent-Specific Instructions

- [Instruction specific to this agent, if any]
- [e.g., tool preferences, model-specific behavior, constraints]
- [Override of a conflicting built-in harness instruction, if any]
```

The `@AGENTS.md` line MUST be unquoted and outside any code fence. Claude Code
skips import parsing inside code spans and fenced blocks, so `` `@AGENTS.md` ``
is inert — it silently loads nothing. Omit the `# [Agent Name]` heading; the
import must be the file's own content.

Other harnesses: use the equivalent import if the harness documents one, and
verify it loads before relying on it. Where none exists, keep the prose pointer:

```markdown
# [Agent Name]

See `AGENTS.md` for project policies and operating rules.

## Agent-Specific Instructions

- [Instruction specific to this agent, if any]
```

Keep minimal. Defer to `AGENTS.md` for all shared policy.

Verify after writing: start the agent and confirm the wrapper resolved (in Claude
Code, `/context` lists `CLAUDE.md` under **Memory files**). An import is
load-bearing and fails silently — if `AGENTS.md` is renamed or moved, the wrapper
becomes empty and every session loses all project rules with no error.

A wrapper can override a built-in instruction in its host agent harness. Use this only when the built-in instruction conflicts with `AGENTS.md`. Name the conflicting instruction and state the required behavior. A pointer to `AGENTS.md` does not by itself displace a harness default.

---

## Roadmap [BP-RM]

This is the core execution model. Work units are prompts for autonomous agent work.

### Structure

```
roadmap/
├── index.md       # Project overview and directory of work units
├── _template.md   # Starting point for new work units
├── [ID]-[slug].md # Individual work unit files (with frontmatter)
└── archived/      # Completed or dropped work units
```

Non-work-unit helper files such as `index.md` and `_template.md` remain unnumbered.

### Work Unit Filenames [BP-RM-FILES]

Roadmap work unit files must use `[ID]-[slug].md`.

- `ID` is a stable numeric identifier used for reference and sorting only.
- Assign IDs sequentially and never change them once assigned.
- IDs do not encode priority, status, or anything beyond initial creation-order assignment.
- Zero-padding is required for lexical sorting.
- Default width is 3 digits.
- A repo can use a different digit width, and must record that width in `AGENTS.md`.

### Numbering Alignment Guidance [BP-RM-FILES-ALIGN]

When adopting numbered work unit filenames in an existing repo:

1. Assign IDs by `created` date when present.
2. If `created` is missing, preserve the current logical or file order.
3. Rename work unit files in both `roadmap/` and `roadmap/archived/`.
4. Update internal references after renaming.
5. Do not renumber existing work units after IDs are assigned.

### Work Unit Frontmatter [BP-RM-FRONTMATTER]

Every work unit file **must** begin with YAML frontmatter for machine parsing:

```yaml
---
title: "Feature Name"
status: draft | ready | active | done | dropped
description: "One-line summary of what this work unit accomplishes"
created: 2024-01-15
updated: 2024-01-20
tags: []
priority: medium                      # high | medium | low
---
```

**Required fields:**
- `title` — Display name for the work unit
- `status` — Current state (see Status Definitions below)
- `description` — One-line summary
- `created` — Date work unit was created (YYYY-MM-DD)
- `updated` — Date of last modification (YYYY-MM-DD)
- `tags` — Array for categorization and filtering
- `priority` — high | medium | low (default: medium)

### Status Definitions

| Status | Meaning | Kanban Column |
|--------|---------|---------------|
| `draft` | Brain dump captured; has open questions | Backlog |
| `ready` | Clarified and executable as-is | Backlog |
| `active` | Currently being worked on | In Progress |
| `done` | Shipped and working | Done |
| `dropped` | Decided not to pursue | (hidden) |

### Legacy Status Migration [BP-RM-MIGRATION]

When aligning older projects:

| Legacy Status | New Status | Migration Rule |
|---|---|---|
| `idea` | `draft` | Keep open questions in `Open Questions`. |
| `planned` | `ready` | The Definition of Ready checklist must pass. |
| `paused` | `active` | Keep status `active` and add blocked context in `Context`. |
| `done` | `done` | No change. |
| `dropped` | `dropped` | No change. |

### Definition of Ready [BP-RM-DOR]

A work unit can be marked `ready` only if all are true:
- `Intent` states what and why.
- `Specification` is concrete and testable.
- `Validation` includes concrete checks (tests/e2e/visual as relevant).
- `Scope` explicitly defines boundaries.
- The unit has one independently verifiable outcome.
  Split independently shippable outcomes or unrelated investigations into separate units; keep coupled steps together.
- `Context` points to key files/constraints.
- `Open Questions` is empty or removed.

If any item is missing, status must remain `draft`.

Scope guidance adapts factor 10 from `references/sources.md` (`[28]`).
Use outcome boundaries rather than a universal tool-call limit.

### index.md Template

```markdown
---
title: "Project Name Roadmap"
goal: "One sentence: what this project exists to achieve."
---

# Roadmap

## Current Focus

[What is actively being worked on right now.]

## Work Units

See individual `[ID]-[slug].md` files in this directory. Use `draft` during clarification and `ready` when autonomous execution can begin.

## Quick Ideas

Ideas not yet promoted to work units:

- [Idea that doesn't need a file yet]
- [Another idea]
```

### _template.md

```markdown
---
title: "Work Unit Title"
status: draft | ready | active | done | dropped
description: "One line"
created: YYYY-MM-DD
updated: YYYY-MM-DD
tags: []
priority: high | medium | low
---

# Work Unit Title

## Intent

[What this accomplishes and why it matters.]

## Specification

[Concrete description of the change. What exists after this is done.]

## Validation

[How to know it's done:]
- [ ] Tests to create/pass
- [ ] E2E flows to run
- [ ] Visual criteria (reference style guide if applicable)

## Scope

[What's not included. Boundaries to prevent drift.]

## Context

[Pointers to relevant files, prior decisions, or constraints.]

## Progress (optional until pause or handoff)

- Checkout: [branch, revision, and relevant uncommitted changes]
- Completed: [verified outcomes]
- Remaining: [unfinished outcomes]
- Validation: [commands, results, source revision or changes tested, and evidence paths]
- Blockers: [missing input or pending approval with its exact scope; otherwise none]
- Next action: [one concrete action]

## Open Questions (draft only)

[Unresolved items. Clear this section before moving to ready.]
```

### Example

A filled-in `ready` work unit lives at `references/work-unit-example.md` (copied alongside this blueprint). Match its concreteness — especially in `Specification` and `Validation` — when promoting a work unit from `draft`.

### Brain Dump to Ready Workflow

When creating a new work unit from a brain dump:
1. Create the file with status `draft`.
2. Ask clarifying questions until scope and validation are concrete.
3. Do not extrapolate uncertain requirements; ask instead.
4. Once questions are resolved, update status to `ready`.
5. A `ready` work unit must be a complete prompt an agent can execute without further clarification.

### Rules

- `roadmap/index.md` existence identifies a compatible project.
- Every work unit file must have valid YAML frontmatter.
- Status lives in frontmatter, not in prose.
- Keep work units concrete enough to execute and validate.
- When a work unit reaches `done` or `dropped`, move the file to `archived/`.
- Update the `updated` field whenever you modify a work unit.

---

## Decision Artifacts [BP-DECISIONS]

Optional. Use for high-impact or irreversible decisions, or when revisiting the same decision.

### Structure

Every decision has a JSON matrix file. Optionally add a markdown companion for narrative context.

```
.decisions/
├── database-choice.json     # Required: authoritative matrix-reloaded decision record
├── database-choice.md       # Optional: human-readable summary
└── auth-strategy.json
```

### JSON Matrix (required)

For each decision, add a `.json` file using `matrix-reloaded` format. Do not execute `matrix-reloaded` CLI commands from agent sessions; use project-provided instructions/schema for the expected JSON structure. The JSON matrix is the authoritative decision record.

### Markdown Format (optional)

```markdown
# Decision: [Title]

**Status:** proposed | accepted | superseded | rejected
**Date:** YYYY-MM-DD

## Context

[Why this decision is needed.]

## Options

### Option A
- Pros: [...]
- Cons: [...]

### Option B
- Pros: [...]
- Cons: [...]

## Decision

[What was chosen and why.]

## Consequences

[What changes. What to watch for.]
```

---

## Knowledge Base Integration [BP-KB]

Optional. Use this for projects that capture AI-generated summaries in an external knowledge tool (Roam Research, Obsidian, Notion, etc.).

### Enable in AGENTS.md

Add a `## Knowledge Base` section to `AGENTS.md` with tool-specific conventions. When present, agents generate structured output ready to paste into the user's knowledge base.

### Thread Summary Format

The `roam-thread-summary` skill (`skills/roam-thread-summary/`) is the canonical generator; it emits a paste-ready block. Its required parent attribution block is:

1. **Thread marker** — `[[ai-thread]]`
2. **Model** — `[[<model-id>]]`, the exact model of the current session
3. **Project** — `[[<project>]]`, the project's declared Roam tag or repository name
4. **Tool** — `[[<tool>]]`, the agentic harness the session runs in (`[[opencode]]`, `[[claude-code]]`, `[[gemini-cli]]`, `[[codex-cli]]`)

Add optional topic-page refs only when the user asks.

### Roam Research Example

Store in `AGENTS.md`:

```markdown
## Knowledge Base

Tool: Roam Research

When asked to generate a Roam summary or thread, use the `roam-thread-summary` skill:
- Required parent block: `- [[ai-thread]] [[<model-id>]] [[<project-name>]] [[<tool>]]`
- Optional refs (only if instructed): topic pages
- Sections: ask user what they want (chronological, functional, Q&A)
```

Output structure:

```
- [[ai-thread]] [[glm-5]] [[agent-blueprint]] [[opencode]]
    - Summary
        - Investigated stale cache issue in `src/cache.ts:142`
    - Files Changed
        - `src/cache.ts` - added TTL validation
    - Next Steps
        - Consider integration tests for cache invalidation
```

### Other Tools

Adapt the format for tool conventions:
- **Obsidian**: Use `#tags` and `[[wikilinks]]` with YAML frontmatter if desired
- **Notion**: Use nested bullet structure with database-compatible formatting
- **Logseq**: Similar to Roam with `[[bracket]]` syntax

---

## Design System [BP-DESIGN]

For projects with visual UI, use `DESIGN_SYSTEM_GUIDE.md` to establish consistent interface patterns.
The guide must use concrete, testable values (tokens/patterns), not only subjective descriptions.

If this project requires visual design and no design system exists:
1. Ask the user if they want to establish a design system.
2. If yes, copy `DESIGN_SYSTEM_GUIDE.md` into the project.
3. Follow its workflow to capture decisions in `.interface-design/system.md`.

Skip for CLI tools, libraries, backends, or other non-visual projects.
