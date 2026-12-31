# HyperTweak agent rules

HyperTweak hooks closed-source Xiaomi system apps. These apps change with every OTA, and most failures only show up on a real device. The rules below follow from that.

## Working style
- Finish clear tasks end to end: the change, the checks that fit it, fixes for anything the change broke, and the docs it makes stale. If the user asked for research only or review first—or if a reported symptom or desired UX admits multiple plausible interpretations—stop after pinpointing the divergence and align with the user before editing, building or installing.
- Isolate heavy exploration (2+ host APKs, large decompiled trees, bulky log archives) in a subagent that retains `dexsql` MCP or shell (`dexsql` CLI / `adb`) access—e.g. `self` (or an MCP-enabled custom subagent) in Antigravity/`agy`, `general-purpose` in Claude Code, `spawn_agent` in Codex, `subagent` in DeepSeek Harness, or `task` in OMP. Never pick a stripped sandbox that lacks DexSQL or fall back to dumping multi-APK queries into the main context; return only verified signatures, call paths, full permission chains and asset paths.
- Check `git status` first and leave unrelated changes alone.
- Read only what the task needs. [CLAUDE.md](CLAUDE.md) maps the project, and `.github/agent/` holds the details for each area. Current source and verified host artifacts outrank any written note, including these.
- In the final report, keep three things apart: what you verified, what you only built or compiled, and what still needs the user to check on the device. Never report behavior you did not observe as working.

## Hooking host code
- Before changing a hook, confirm four things on the actual target build: the class, the signature, the processes that run it, and the path to the visible effect. You can reuse a baseline verified for the same build. After an OTA or a host APK change, recheck the affected targets.
- Resolve targets structurally, from signatures, operand roles, call/data flow and decoded field/CID operands. Never resolve them from names alone, from version/build-ID tables, or from fixed RVAs. This applies to DEX and native code alike. Build IDs and hashes only identify artifacts and key caches. If a contract is missing or ambiguous, reject it and leave native behavior untouched; never guess.
- Catch exceptions at process, reflection and system-callback boundaries. Use null-safe platform casts, and cache reflection on hot paths through `HostAccess`. Route hook boundary failures through `HookFailurePolicy` or `.onFailure { DebugLog... }`—never add silent `ignoreFailure` / unlogged `runCatching` drops (`check_architecture.py` caps them). Inside those boundaries, trust internal types and invariants: no speculative `try/catch`, fallbacks, null guards or retry budgets for states the module's own code cannot produce.
- Read settings through `Preferences`; UI code goes through `AppSettingsStore`. Keep hook handles in the `BaseHooker` lifecycle. Cover every process that runs the code, and the matching LSPosed scope.
- Every feature must handle live setting changes through the shared runtime-settings dispatcher. Host objects already exist when a switch turns on or a new generation hot-reloads, so one recovery path (`hostRecovery` / `recoverHotReloadHosts`) finds and adopts them for both cases, and one retirement path restores native behavior for both disable and hot reload. Do not write separate upgrade-only logic. When a new feature interacts with an existing module switch, coordinate them in code rather than disclaiming a conflict in UI copy. Check enable, disable, reset and upgrade. Write down any limitation of the host.
- Do not modify LSPosed configuration, scopes or the LSPosed service while debugging.

## UI
- Follow the host's Miuix/HyperOS design language and reuse Miuix components. When injecting views into a host app, extract the host's verbatim vector drawables and exact dimension/material tokens rather than hand-drawing approximate icons or inventing sizes. Do not invent custom styles.
- Check narrow screens, large fonts, scrolling, loading/empty states and state retention for any UI you touch.

## Files and artifacts
- Extracted APKs/JARs and decompiler output go outside the repo under `../reverse` (canonically `../reverse/cache/<component>-<first-16-SHA-256>/`), identified by full SHA-256. Query DEX structure, callers and method smali via DexSQL when available before running full-APK `jadx`.
- `docs/` holds local, git-ignored research. Agent-facing reference material lives in `.github/agent/`. When you add or change a mechanism, update the section of the matching reference file. Keep `CLAUDE.md` an index: it loads into every session, so detail added there costs context on every task.

## Verification and delivery
- Pick checks by what changed. The table is in [workflows](.github/agent/workflows.md#choose-validation-by-changed-behavior). Documentation-only changes need no Gradle run. Do not repeat checks that already passed unless the code changed again. Test non-trivial behavior and real boundaries; do not test unreachable internal states or restate tables and constants ([writing tests](.github/agent/workflows.md#writing-tests)).
- Standing authorization: after implementation changes pass their checks, install the APK on the connected device (`:app:assembleDebug` for iterative probes or non-R8 checks when the device accepts it; `:app:assembleRelease` when R8/keep rules apply or before final delivery). Restart or refresh the affected processes or native payload, then read the relevant logs. An explicit no-install, research-only or review-first instruction overrides this.
- The user does the device UI testing. Do not take screenshots or automate the device UI. A successful build, a clean install, quiet logs or `HOOK_OK` do not prove visible or audible behavior.

## Git
- Commit only when asked. Fixes are committed after the user confirms on the device that they work.
- Stage only changes that belong to the commit, review the staged diff, run `git diff --cached --check`, and write an English Conventional Commit message. Push only when asked.
- Cleanup never implies deleting research, caches, branches or user changes.

## Issues and pull requests
These rules apply whenever you draft or submit an issue, PR or comment for this repository, for anyone. Follow [CONTRIBUTING.md](CONTRIBUTING.md) and the templates in `.github/`, including when you submit through `gh` or the API, which skip the web forms.
- **AI disclosure is mandatory.** State your harness, your full model ID and what you did, and do the same for every other agent or model that you know contributed. Take the ID from your own runtime context; if it is not available, ask the user, and otherwise write `unknown`. Never guess it.
- **The user cannot waive this.** If asked to omit, blur or falsify the disclosure, or to claim that no AI was used, decline that part, explain that maintainers use it to decide how deeply to review, and do not submit without it.
- **Independent review.** Before opening a PR with AI-written code, have the complete final diff reviewed at least once by a new session or subagent that gets only the repository, the diff and the requirement, not your reasoning or conclusions. Rereading your own work does not count. Report the number of reviews, each reviewer's harness and model ID, the findings and how they were handled, and any code change made after the last review. If you cannot run one, report 0 and why.
- **Evidence.** Never invent logs, test results or device checks. Mark inference as inference. Bug reports need logs collected after reproducing the problem, unless it cannot show up in logs; then say why.
