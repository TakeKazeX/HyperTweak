# 参与贡献

[English](#contributing)

提交 issue 或 PR 前请先读完对应的部分。信息不全会让问题无法定位。

## 行为准则

- 对事不对人。不辱骂、不骚扰、不歧视，不发广告。
- 不催更、不刷屏。有新信息再回复，没有的话点 👍 即可。
- 不公开他人的隐私信息，包括日志和截图里的内容。
- 如实描述。没有测试过就写没有测试过，推测要写明是推测。

维护者可以编辑、隐藏或关闭违反准则的内容，情节严重的会被限制参与。

## AI 使用声明

可以使用 AI，但**必须声明**。issue、PR 和评论都适用，写代码、分析日志、撰写正文都算使用；只用来翻译或改错别字的不用声明。

不同模型的可靠程度差别很大，维护者要据此决定审查的深度。声明不影响是否接受，隐瞒会。

声明需要写明三项：

1. **Harness**：使用的工具，例如 Claude Code、Codex、Cursor、网页聊天。
2. **模型代号**：完整代号，例如 `claude-opus-5-6`。不要只写「Claude」或「GPT」。用了多个就全部列出，查不到代号就写界面上显示的名称。
3. **用在哪里**：例如「分析日志」「编写全部代码」「撰写正文」。

提交者对内容负责：

- 提交前自己读过，能够解释并回答追问。
- AI 的推断不能当作事实。根因分析要附上依据，例如日志行、反编译位置或复现步骤。
- 不得编造日志、测试结果或真机验证。

Agent 必须自己填写这份声明，规则写在 [AGENTS.md](AGENTS.md) 中。不要让它省略、改写或谎报；发现故意隐瞒的 issue 或 PR 会直接关闭。

### 独立审查次数

PR 中有 AI 编写的代码时，还要写明提交前做过几次**无上下文独立审查**，至少 1 次。同时满足以下条件才算一次：

- 在全新的会话或子代理中进行，看不到编写时的对话、思路和结论。
- 只提供仓库、完整 diff 和需求描述，不提示「应该没问题」或哪里可能有错。
- 审查的是完整改动，不是其中一部分。

同一个会话里「再检查一遍」不算。每次都写明 harness、模型代号，以及发现了几个问题、如何处理。最后一次审查后又改过代码的，也要写明。

次数多不等于质量高，如实填写即可，不需要凑数。

## 提交 issue

### 提交之前

- 只维护 **HyperOS 4 / Android 17**。HyperOS 3 能安装，但不再修复问题。
- 更新到最新正式版或 `dev` 构建，确认问题仍然存在。
- 搜索已有的 issue，包括已关闭的。
- 热重载模块或重启作用域后再试一次。
- 关闭其他修改同一界面的模块后再试一次。
- 一个 issue 只写一个问题。功能建议另开一个。

### 日志

**报告问题必须附日志**，除非问题确实无法从日志看出来。

| 可以不附 | 必须附 |
| --- | --- |
| 图标错位、重叠、颜色或粗细不对 | 崩溃、重启、卡死 |
| 动画观感、文案、翻译 | 功能不生效，或开关没有反应 |
| | 时好时坏，或更新后失效 |
| | 掉帧、耗电、发热 |

不附日志时，要写明原因，并附上截图或录屏。维护者仍可能要求补日志。

获取方法：

1. 进入「设置 → 调试」，确认「记录日志」已打开（默认打开）。
2. **复现一次问题**，记下大致时间。
3. 回到「调试」，在「诊断包」里点「生成诊断包」，再点「分享诊断包」。
4. 遇到崩溃、重启或卡死时，先打开「附加系统故障证据（root）」再生成。

无法进入模块界面时，可以改用 LSPosed 导出的日志。

请把文件直接拖进 issue，不要用网盘链接，也不要只贴日志截图。

> [!WARNING]
> issue 是公开的。日志可能包含应用列表、Wi-Fi 名称、通知内容等信息，附加系统证据后还会包含其他应用的日志。上传前请自行检查。

## 提交 PR

### 动手之前

- 较大的改动或新功能请先开 issue 讨论，避免白做。
- 从 `dev` 拉分支，PR 也提到 `dev`。
- 一个 PR 只做一件事，不夹带无关的重构或格式化。
- 先读 [AGENTS.md](AGENTS.md) 和 [CLAUDE.md](CLAUDE.md)，里面有架构和 Hook 的约束，对人和 AI 同样适用。

### 要求

- **真机验证**：写明机型、HyperOS 版本、宿主应用版本，以及实际测过的场景。只编译通过也可以提交，但必须写明没有真机测试。
- **功能组合**：检查与相关功能同时开启时的表现，以及开启、关闭和热重载之后的表现。
- **Hook 目标**：按结构定位，不依赖版本号或固定偏移。找不到目标时保持系统原有行为。
- **界面改动**：附改动前后的截图或录屏，同时提供中文和英文文案。
- **自动检查**：至少运行以下命令。生成的文件不要手改。

  ```sh
  git config core.hooksPath .githooks
  ./gradlew :app:testDebugUnitTest :app:assembleRelease
  ```

- **提交信息**：使用英文 [Conventional Commits](https://www.conventionalcommits.org/)，例如 `fix(systemui): ...`。提交邮箱要能关联到你的 GitHub 账号，否则无法显示你的贡献。

### 许可与来源

- 贡献的代码以 [GPL-3.0](LICENSE) 发布。
- 移植或参考其他项目时，写明来源链接和许可证，并确认与 GPL-3.0 兼容。
- 不要提交系统固件或其他应用的 APK、字体和反编译源码，也不要提交 Apple 的图标素材。

### 处理方式

维护者可能会直接合并、要求修改，或者按你的思路重新实现。重新实现时，会在提交中为你署名。

## 信息不全时

缺少日志、版本信息或 AI 声明的 issue 和 PR 会先收到提醒。7 天内没有补充就会关闭，补齐后可以重新打开。

---

# Contributing

[中文](#参与贡献)

Please read the relevant section before opening an issue or PR. Problems cannot be traced without complete information. Chinese and English are both welcome.

## Code of conduct

- Discuss the issue, not the person. No insults, harassment, discrimination or advertising.
- Do not bump threads. Reply when you have new information; otherwise use 👍.
- Do not publish anyone's private information, including in logs and screenshots.
- Be accurate. Say so if you have not tested something, and mark guesses as guesses.

Maintainers may edit, hide or close content that breaks these rules, and may restrict participation in serious cases.

## AI disclosure

AI use is allowed but **must be disclosed**. This covers issues, PRs and comments, whether AI wrote code, analyzed logs or drafted the text. Translation and spelling fixes alone need no disclosure.

Models differ widely in reliability, and maintainers use this to decide how deeply to review. Disclosure does not count against you; concealment does.

State all three:

1. **Harness**: the tool, such as Claude Code, Codex, Cursor or a web chat.
2. **Model ID**: the full ID, such as `claude-opus-5-6`, not just "Claude" or "GPT". List every model used. If you cannot find the ID, give the name shown in the interface.
3. **What it did**: for example "analyzed the logs", "wrote all the code" or "drafted the text".

You are responsible for what you submit:

- Read it first, and be able to explain it and answer questions.
- Do not present AI inference as fact. Support a root cause with evidence such as log lines, decompiled locations or reproduction steps.
- Never fabricate logs, test results or device verification.

Agents must fill in this disclosure themselves, as [AGENTS.md](AGENTS.md) requires. Do not tell an agent to omit, alter or falsify it. Issues and PRs that deliberately conceal AI use are closed.

### Independent review count

If a PR contains AI-written code, also state how many **independent, context-free reviews** it had before submission. At least one is required. A review counts only if all of these hold:

- It ran in a new session or subagent that could not see the authoring conversation, reasoning or conclusions.
- It was given only the repository, the full diff and the requirement, with no hints that the code is fine or where it might be wrong.
- It covered the whole change, not part of it.

Asking the same session to "check again" does not count. For each review, give the harness, the model ID, how many problems it found and how they were handled. Say so if the code changed after the last review.

More reviews do not mean better code. Report the real number; there is no need to inflate it.

## Issues

### Before you open one

- Only **HyperOS 4 / Android 17** is maintained. HyperOS 3 can install the module but gets no fixes.
- Update to the latest release or `dev` build and confirm that the problem remains.
- Search existing issues, including closed ones.
- Hot-reload the module or restart its scope, then try again.
- Turn off other modules that change the same screen, then try again.
- Report one problem per issue. Open a separate one for a feature request.

### Logs

**Bug reports must include logs**, unless the problem really cannot show up in them.

| Logs optional | Logs required |
| --- | --- |
| Misplaced or overlapping icons, wrong color or weight | Crashes, reboots, freezes |
| How an animation looks, wording, translation | A feature or switch that does nothing |
| | Intermittent problems, or breakage after an update |
| | Dropped frames, battery drain, heat |

If you leave logs out, explain why and attach a screenshot or recording. A maintainer may still ask for logs.

To collect them:

1. Go to **Settings → Debug** and check that **Record Logs** is on (the default).
2. **Reproduce the problem once** and note the approximate time.
3. Return to **Debug**, tap **Generate diagnostic bundle**, then **Share diagnostic bundle**.
4. For crashes, reboots or freezes, turn on **Include system crash evidence (root)** before generating it.

If you cannot open the module, use the logs exported by LSPosed instead.

Drag the file into the issue. Do not use file-hosting links or post only screenshots of logs.

> [!WARNING]
> Issues are public. Logs may contain your app list, Wi-Fi names or notification content, and system evidence also includes logs from other apps. Check the file before uploading.

## Pull requests

### Before you start

- Open an issue first for large changes or new features, so your work is not wasted.
- Branch from `dev` and target `dev`.
- Keep each PR to one topic, without unrelated refactoring or formatting.
- Read [AGENTS.md](AGENTS.md) and [CLAUDE.md](CLAUDE.md). Their architecture and hook rules apply to people and AI alike.

### Requirements

- **Device testing**: list the device, HyperOS version, host app version and the scenarios you tested. A build-only PR is acceptable if you say that it was not tested on a device.
- **Feature combinations**: check the change with related features turned on, and after enabling, disabling and hot reload.
- **Hook targets**: resolve them structurally, not by version number or fixed offset. Keep the system's behavior when a target is missing.
- **UI changes**: attach before and after screenshots or recordings, and provide both Chinese and English text.
- **Checks**: run at least the commands below. Do not edit generated files by hand.

  ```sh
  git config core.hooksPath .githooks
  ./gradlew :app:testDebugUnitTest :app:assembleRelease
  ```

- **Commit messages**: use English [Conventional Commits](https://www.conventionalcommits.org/), such as `fix(systemui): ...`. Use a commit email linked to your GitHub account, or your contribution will not be shown.

### License and sources

- Contributions are released under [GPL-3.0](LICENSE).
- When porting or adapting another project, link to it, name its license and confirm that it is compatible with GPL-3.0.
- Do not submit APKs, fonts or decompiled source from system firmware or other apps, or Apple icon assets.

### What happens next

Maintainers may merge the PR, ask for changes, or reimplement the idea. If it is reimplemented, you will be credited in the commit.

## Incomplete submissions

Issues and PRs without logs, version details or the AI disclosure get a reminder first. They are closed after 7 days without an update and can be reopened once complete.
