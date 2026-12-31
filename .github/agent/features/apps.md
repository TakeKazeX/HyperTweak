# Other system apps: downloads, Google, PA, recorder, screenshot, HTML Viewer, browser redirection

Part of the [feature reference](../features.md). Search by feature or class name and read only the matching section.

## GetApps

- Market schema 4 validates both search lists and the Mine visibility decision. After `SearchTextViewSwitcher.setData`, rotation stops and labels and payload clear; disable restores the latest host data. `checkShown` still runs and its boolean is preserved for security checks; only `MineAppSecurityView` hides.
- `PageConfig` builds the pager from `TabInfo.fromJSON`; only `incentive_membership`, `must-have` and `xiaomishipin` are filtered, keeping at least one child. A built pager (like the bottom tabs) needs a store restart.
- Software uses a local WebView: only `software.html` with `ref_config=software_sub5` gets a removable stylesheet. Recheck the device web bundle separately from the APK. Contracts: `docs/apps/MARKET_IMPLEMENTATION_20261101.md`.

## Downloads

- Detail hooks pick a renderer by semantic evidence and bind the original URL field from the host clipboard consumer; same-prototype helpers and other URL-like fields are not evidence.
- `DownloadFocusNotificationHooker` (provider process) gives each task its own notification with the host's native `file_download` focus payload, so SystemUI renders it with its own templates. Active and paused tasks share `1:<source>:<id>` (pause/resume never recreates the island); successes use `3:<source>:success:<id>`. Failures stay native.
- The icon URL is cleared because the host's async icon queue is keyed by package + URL and would hold back same-source peers.
- `DownloadNotifier.cancelAll` (on service restart) keeps marked notifications and seeds the new notifier's `mActiveNotifs`; otherwise every island is torn down and re-posted. Settings refresh replays only tasks represented by posted notifications and rejects the whole replay if any identity is missing.
- `DownloadFocusAuthPluginHooker` (SystemUI plugin) runs the native auth-success callback only for a marked, validated provider notification; it never changes the XMS allowlist or focus whitelist.

## Google

- Ask Screen resolves the `vidcip` thumbnail owner, OMNI eligibility and (on older hosts) the search-box hint model from DEX. Google App 17.84.12+ gates `setHint` directly on eligibility; 17.83.19+ removed the attachment branch; 17.77.19 added the suppression flag among the booleans before `Executor`, so parameter grouping cannot identify fields. Each optional sub-contract fails closed independently.
- Enable eligibility through the method, never by mutating the coordinator's cached boolean: that leaks `srpToAimEnabled` into Lens and breaks model switching.
- Remembered model: the default-model method is an instance method on 17.84 and static on 17.86.10+; match its signature and its call to the fallback selector, not its staticness. `modelPersistence=unresolved` in the `HOOK_OK Lensient bridge` log means the choice is neither saved nor restored.
- Image generation is not unlockable: the client already sends `udm=50`, `imgn=1`, `azm=4` and the server answers with search, so those gates were retired.
- With a missing hot-reload snapshot, `HotReloadOrchestrator` recovers the living `:googleapp` after verifying package, UID and source path. Settings received during DEX preparation apply at publication.
- On OS4 the launcher already plays the Circle to Search long-press haptic; SystemUI plays no extra click.

## Personal Assistant widget picker

`AndroidWidgetPickerHooker` resolves the native classic-widget footer lifecycle, navigator and source; chooser reflection resolves lazily and cannot block entry registration. WidgetContainer owns binding, placement and persistence. Native addition selects the unique abstract WidgetContainer operation; the default `startAddAnimation` has the same parameters and must not count toward uniqueness. A resolver exception shows a load failure; the empty-provider message is only for an empty list. Contract: `AndroidWidgetPickerApkTest` (`PERSONAL_ASSISTANT_APK`).

## Screen recorder

Hooks act where the `com.miui.screenrecorder` main process prepares destination and frames. The path hook redirects the directory and the matching pending MediaStore insert to `Movies/ScreenRecorder` for the whole preparation; a failed mkdir keeps native for that save. The frame hook extends only the dropdown's label and value arrays from refresh modes and encoder capabilities; unsupported saved rates fall back to the host default. Advertised support does not prove recorded cadence. Contract: `ScreenRecorderHostContractTest` (`SCREEN_RECORDER_APK`).

## Screenshot

- Auto-framing resolves its request/save/worker/preview graph with `ScreenshotFrameResolver` by operand roles; missing contracts prevent save enrollment.
- `ScreenshotClipboardHooker`: only the gate read inside the native clipboard publisher follows the module switch (including blocking copies when off); no Secure setting changes.
- `ScreenshotSaveDirectoryHooker` redirects the shared Pictures/DCIM decision for both filesystem and MediaStore paths; each AsyncTask save fixes its choice across path calculations. Existing files never move.
- Contracts: `SCREENSHOT_APK`.

## Dock page and IME

- The Dock page has one switch (`launcher_native_pad_dock`), a live preview and the glass size card for `launcher_native_dock_glass`; drags drive the preview, releases write. The adaptive flag is a bit of the packed value, so reset, backup and snapshot carry it. Opening the page runs `migrateLegacyDockBackground` for the removed WMS Surface style. Native contracts: [native.md](../native.md).
- IME raising reads the layout from `InputMethodService.mRootView`. `AospImeHooker` installs only in the processes the selected keyboard's `InputMethod` services declare (`ImeServiceProcess`); an unknown answer installs everywhere.

## HTML Viewer freeze and OTA notification replay

- Millet switch: the system_server hook treats only HTML Viewer as eligible at the final `systemapp` decision; other Millet checks stay, and no lists or processes are touched.
- OTA Super Island replay: an authenticated Settings provider relay reaches the signature-protected HTML Viewer provider, which reruns its stock notification publisher from the cached OTA response. Needs the Settings and HTML Viewer scopes.

## Camera

- Config hooks install synchronously at `CameraApplicationInit` (before `Application.onCreate` builds modes) with `DexRuntime.synchronousScan`. A warm start must never build the camera operand index (35k classes, 0.2–0.8 s on the install thread): every bytecode lookup goes through `cachedUnique` / `cachedMethods` / `cachedField` / `cachedValues`, validated by reflection on a hit. `DexOperandIndex: loaded ... thread=main caller=...` names a new uncached query.
- `CameraWatermarkHooker` is not needed before modes are built, so it uses `prepareCachedDexTargets` and publishes ~2 s later on a cold cache.
- `CameraCapabilityHooker` holds the unlocks that only lift one capability getter, with gates in `CameraCapabilityGates` (check with `CAMERA_GATE_APKS`, a path-separated APK list). The getters are inlinable, so their direct callers are deoptimized. Style version 2 selects the color-pad filter panel. Wide depth expansion and video scene suggestions only open the app side: the HAL must still return wide depth data or scene results. Camera 6.8 has no separate video scene bit, so that gate stays unresolved and native there. ID photo needs no unlock: 6.8 opens it on every CN phone.

## Media editor

- The second CameraWatermark tab hosts independent editor switches and the existing watermark controls. The editor switches use GATED_FEATURES and never depend on the watermark master.
- On 2.10.43.3.4 the candidate menu is pruned by a static ArrayList filter. Resolve its boolean callees by their consumers and field reads. The AI catalog snapshots motion deblur and composition eligibility at initialization and requires PhotoShopApp. Adopt entries by model key after app attachment, leave the two gates native until adoption, reapply on settings delivery and restore original bits on retirement. Reopen the editor to rebuild a visible menu. An already fetched model catalog may need a process restart.
- The local photo and video Leica menus share a gate. LCC selects four filters before the six-filter branch and also controls the Leica variant of Legendary. Suppress that check and the watermark LCC override only inside the two local list builders. Change only device lists in newly constructed cloud repository records, preserving business, time and renderer checks. The Xiaomi Legendary variant still requires compatible capture metadata.
- Check with a compatible image and the actual service. A visible entry cannot establish download, inference or export success. The native adjust tool uses AUTO_ENHANCE. A separate AIBEAUTIFY route lacks a registered module on this build.

## Default-browser redirection

- One `WHEN_ENABLED` switch per host on `Route.DefaultBrowser`. `rules/shared/DefaultBrowserRedirect` re-targets only a VIEW HTTP(S) intent pinned to a Xiaomi Browser package, or a `mibrowser:…web_url=` link, to the resolved default; no default, or one that cannot open the URL, keeps the host intent. Every hook rewrites a host-built intent at its factory; there is no `startActivity` catch-all. Research: `docs/apps/DEFAULT_BROWSER_REDIRECT_PLAN_20261128.md`.
- Hosts: Settings router helper; Taplus `mibrowser://home?origin=contentextension` factory; XiaoAi recognition and card factories plus the bubble action's URI parser (bubbles carry ready-made URIs that bypass the factory; a schemeless `web_url` becomes `http://` only for a dotted host or IPv4); Mi Share's open-intent builder (retargeted inside its availability check only while the builder runs) and icon loader.
- Xiaomi Search: the browser-bound searches end in one static launcher that wraps the engine URL for Xiaomi Browser's full-search activity; a before-hook starts `VIEW <url>` in the default browser with `EXTRA_APPLICATION_ID` and skips it. AI search and the `uiMode 0x2000` `WEB_SEARCH` intent (query only, no URL) stay native. This is the one hook that starts the browser itself, because there is no URL intent to rewrite.

## Xiaomi Search engines

- `QsbEngineHooker` inserts `QsbExtraEngines` into both scenes' engine map and list after the visible host engines and raises the count (the parser truncates to it). Non-`sogou` keys use an `ht_` prefix and carry `data:` PNG icons. Install and retirement repost the provider's own parse task, so a living host updates. Disabling while an added engine is selected leaves an unknown key; searches use the host's fallback until the user picks again.
- `QsbEngineRefreshHooker` answers "up to date" for the engine dataset only, so the server can no longer push `resetSearchEngineData`.

## XMSF focus authentication

`UnlockFocusAuthHooker` (every XMSF process) resolves the AuthError-to-Bundle dispatch. On XMSF 7.6.0-C (`b92fede4…`) success is inlined in `AuthManager.innerAuth`, so the hook returns `result_code=0` with the original params and also delivers through the callback's `void(Bundle)`. Failed notifications already shown need reposting by their app.

## Module entry in system Settings
- `SettingsHooker` adds the entry after `MiuiSettings.updateHeaderList(List)`. The home list draws adjacent headers with the same `groupId` as one card, so `SettingsHeaderPlacement` picks both the index and the group.
- `show_in_settings_position`: top (default) sits below `my_device` in its card. Bottom goes right below the last module entry found after `application_settings`, in that entry's card; without one, to the end of the list in a new card. Other modules anchor their "bottom" after `app_timer`, or append to the list, usually copying the previous row's group, so the end of the list alone would miss them.
- Native rows are told apart by their `R.id` values (`0x7f…`). The hook runs at `PRIORITY_HIGHEST`, so its after-step sees entries other modules added at lower priority.
