# Other system apps: downloads, Google, PA, recorder, screenshot, HTML Viewer, browser redirection

Part of the [feature reference](../features.md). Search by feature or class name and read only the matching section.

## GetApps

In the main process, Market schema 4 validates the two search lists and the Mine visibility
decision. After SearchTextViewSwitcher.setData, stop rotation and clear both labels and the
click payload. Restore the latest host data on disable or retirement. Let checkShown run
and preserve its boolean for security checks, then hide only MineAppSecurityView. The MARKET
dispatcher reapplies both policies to existing windows after installation and settings changes.

PageConfig builds the pager and its indexes from TabInfo.fromJSON(JSONArray). Filter only
`incentive_membership`, `must-have` and `xiaomishipin` under `native_market_home` before those indexes are built. Keep at least
one child. Like the bottom tabs, an already built pager needs a store restart.

For HomeFeatureTabFragment, filter horizontalApps and verticalHotWords from the result of
tryFilter, preserving the source for rebinds on settings changes and retirement. For verticalApps,
let SpecialEffectHelper clear the dynamic background and button by rejecting the theme.
Software uses a local WebView. Only software.html with ref_config=software_sub5 gets a removable
stylesheet for the carousel and scrolling banner. Recheck the device web bundle separately from the APK.

## Downloads, credentials and Google AIM

Download detail hooks select a semantically evidenced renderer, derive the download-model argument position and bind the original URL field from the host clipboard consumer. Same-prototype helper methods and other URL-like fields do not count as evidence. Credential row actions match the real Boolean-returning native launch call.

Google Ask Screen resolves the `vidcip` thumbnail owner, native OMNI eligibility and (when present)
the legacy search-box hint model from DEX. Older hosts (through Google App 17.83.x) guard the
contextual hint via a separate search-box model constructor boolean (with optional `attachment`
and `suppressHint` flags); Google App 17.84.12+ removes that model boolean and gates
`TextView.setHint(CharSequence)` directly on the OMNI eligibility method, so the resolver accepts
a direct eligibility-controlled `setHint` caller with no separate hint-model constructor hook. When
the legacy hint consumer still has an eligibility-gated `ImageView.setImageBitmap` attachment
branch, the resolver proves that attachment flag (and fails closed if the branch exists but cannot
be proven); when the host removes that branch (Google App 17.83.19+), `attachment` is null. When
the model's hint renderer branches between an empty hint and the supplied string resource, the
resolver records that suppression flag separately. All overridden fields require direct, unique
constructor assignments. Google App 17.77.19 adds the suppression flag among the booleans before
`Executor`, so that parameter grouping cannot identify the fields to enable.
Cache schema 10 stores the individual roles (with optional legacy hint model / `attachment` /
`suppressHint`, model-indicator badge gate, and remembered-model persistence). In OMNI, the live
override enables eligibility through the eligibility method without mutating the coordinator's
cached boolean (mutating that field leaks `srpToAimEnabled` into Lens capabilities and breaks model
switching), enables the contextual hint (and attachment when present), and clears the proven
suppression flag. Image generation is not unlocked: on Xiaomi's OMNI entry the client already sends
`udm=50`, `imgn=1` and `azm=4` and the server still answers with search, so the former
`TOOL_MODE_IMAGE_GEN` gates (schema 8–9) are retired as inert hooks. When the host exposes the `MODEL_MODE_UNSPECIFIED` /
`MODEL_MODE_GEMINI_REGULAR` enum, the resolver also independently proves the text-input peer's
model-indicator badge boolean and the plus-menu model selector + default-model selector (recording
the user's chosen model number in host `SharedPreferences` and reapplying it when no override flags
are set and the server's supported-model list includes it). Each optional sub-contract fails closed
independently if missing or ambiguous. Disable and generation
retirement restore the original values. Google renders them on its next native bind.
With a missing or empty hot-reload package snapshot, `HotReloadOrchestrator` recovers the living
`:googleapp` application after verifying its package, UID and source path. It keeps the
saved hooker state and runs the same deferred resolver used on cold start.
Committed settings received during DEX preparation are applied to living models at publication,
using the latest snapshot. The settings dispatcher does not retry while the resolver is pending.

On OS4, the Xiaomi Launcher plays the light-impact haptic when it recognizes a
navigation-handle long press for Circle to Search. SystemUI admits the forwarded request
and starts contextual search without playing another click. There is no OS4 setting for
the retired extra click. The saved preference still decodes for legacy feedback paths.

`DownloadFocusNotificationHooker` (provider process) gives each task its own notification
and the host's native `file_download` focus payload; SystemUI renders it with its own
templates, text layout and animation. Five structural boundaries only:
- The static tag builder splits active/waiting tasks to `1:<source>:<id>` (user-paused 193
  keeps that identity so pause/resume never recreates the island) and successes to
  `3:<source>:success:<id>`, keeping native completion channels, open/hide intents and
  auto-cancel. Failures and other tags stay native.
- `updateWithLocked` captures the live notifier/collection for settings refresh.
- `NotificationHelper.notify` attaches `miui.focus.param` / `pics` / `actions` plus the
  `hypertweak.download.focus.task_id` marker, and clears the icon URL (the host's async icon
  queue is keyed by package + URL and would hold back same-source peers). A tag without a
  snapshot is published natively.
- The native notification receiver handles the injected pause/resume broadcasts.
- `DownloadNotifier.cancelAll` (called when a stopped service restarts, e.g. resuming while
  all tasks are paused) keeps marked task notifications and seeds the new notifier's
  `mActiveNotifs` with their tags and posted `when`; the native stale-tag sweep then cancels
  tasks that are gone. Otherwise every island is torn down and re-posted.
Text comes from the provider's own string resources, speed from the notifier's
`mDownloadSpeed`, icons from its `file_icon_*` drawables (island slots use a 15%-inset copy).
Completion uses the native recorder's done style: the big island's right `picInfo` and the
small island show its green check (redrawn from the recorder's 22dp finish vector), with no
percentage, bar or action. Settings refresh rediscovers
`DownloadService` via `ActivityThread.mServices`; a stopped service falls back to the
retained notifier and replays only tasks represented by posted notifications (marker or
native `extra_click_download_ids`), rejecting the whole replay if any identity is missing.

`DownloadFocusAuthPluginHooker` (SystemUI plugin) runs the native auth-success callback only
for a marked, identity-validated provider notification. It never changes the package-level
XMS allowlist or the focus whitelist; native per-app `canShowFocus` still applies. There are
no SystemUI title, mount or row hooks: long file names follow native island truncation.
Validation: `DownloadFocus*Test`; the user checks
multiple downloads, pause/resume, completion, enable/disable/reset and hot reload on device.

## Personal Assistant widget picker

The PA main-process `AndroidWidgetPickerHooker` resolves the existing native classic-widget footer lifecycle, navigator and source. Catalog gates resolve independently, including Kotlin accessors; chooser reflection is resolved lazily and cannot prevent entry registration. Assistant
source gets the native entry and a host Miuix provider chooser; desktop navigation
keeps its stock route. WidgetContainer owns AppWidget binding, host views, placement
and persistence; configuration uses the native bridge Activity. The resolver caches
reflection for interaction paths and rejects missing/ambiguous contracts. Set
`PERSONAL_ASSISTANT_APK` to the verified APK to exercise the bytecode contract test.

PA native addition selects the unique abstract WidgetContainer operation by
signature and modifiers; default startAddAnimation has the same parameters and
must not participate in uniqueness. The shared selector is tested against JVM
reflection fixtures and the real target DEX. A resolver/dialog exception shows a
load failure; the host empty-provider message is reserved for an actual empty list.

## Screen recorder

The OS4 screen recorder page has independent, default-off destination and frame-rate switches.
Its contracts resolve separately from the currently installed recorder APK. The settings fragment,
controller, MediaStore insert and folder links run in `com.miui.screenrecorder`. The package also
declares a separate core service. The hooks act where the main process prepares the destination
and frame configuration.

- The path hook redirects the public recording directory and the matching pending MediaStore
  insert during preparation. It follows the directory choice for the whole preparation call.
  Album, existence query and document URI consumers use `Movies/ScreenRecorder` when enabled.
  Existing recordings stay in their original directories. A failed directory creation keeps the
  native destination for that save. Existing notifications can retain previously built folder intents.
- The frame hook extends only the host frame dropdown's label and value arrays using the
  selected resolution, physical refresh modes and advertised surface-encoder capabilities for
  both orientations. It keeps the host frame list and bitrate table intact. Unsupported saved
  rates above the host list use the host default at recording start. The common runtime settings
  dispatcher refreshes the living settings fragment, found via the host activity and its native
  fragment tag, including after hot reload and upgrades from builds without this feature. A native
  resolution change also refreshes the dropdown. Advertised support does not measure recorded
  frame cadence under variable refresh, load or thermal limits.

Set `SCREEN_RECORDER_APK` to run `ScreenRecorderHostContractTest` against the verified APK.

## Screenshot, Dock and IME

Screenshot auto-framing resolves its full-screen request/save/worker/preview graph and mutable
MediaStore fields with `ScreenshotFrameResolver`, using operand roles and call relationships.
No APK hash allowlist, version mapping, or obfuscated member table is used. Missing or ambiguous
contracts prevent save enrollment. `SCREENSHOT_APK` runs bytecode and renamed/duplicate/missing
contract tests against a real APK. `FRAMEWORK_JAR` checks IME root contracts.
The phone Hotseat background uses the Launcher’s native material and enters with the unlock
animation. On supported versions it follows the system’s classic blur and glass setting.
The page has one switch (`launcher_native_pad_dock`), a live preview and the glass size
card (an adaptive width switch, then height with 0 = fill, horizontal margin, bottom offset,
radius) backed by `launcher_native_dock_glass`; slider drags drive the preview, releases write
the setting. The adaptive switch is a flag bit of the same packed value, so reset, backup and
the native snapshot carry it; "reset dimensions" keeps its state. With it on, the horizontal
margin slider is disabled and shows the default margin the Launcher uses
(`NativeDockGlassGeometry.effectiveMargin`), and the preview shows three centered icons and
the glass one cell narrower.
The old WMS Surface style and its Launcher frame observer are removed. An earlier generation
retires its own Surfaces, motion channel and renderer leases in `onPrepareHotReload`. Opening
the page calls `migrateLegacyDockBackground`, which removes `launcher_dock_background` in one
acknowledged patch and enables the native switch if the old style was on. The preview renders
the default Bionic glass token on a plain View with the same insets as the native factory
(`NativeDockGlassPreviewGeometry`). Native target and frame contracts are in
[native.md](../native.md#native-dock-glass).
IME raising obtains
the current layout from `InputMethodService.mRootView`, without private resource integers.
`AospImeHooker` installs only in the processes that the selected keyboard's
`android.view.InputMethod` services declare (`ImeServiceProcess`, e.g. WeType `:hld`). The
plan and late keyboard selection both check this. An unknown answer (no PackageManager, failed
query, no declared service) installs everywhere, as before.

Screenshot clipboard copying has its own `ScreenshotClipboardHooker`, independent of frame resolution.
Its structural resolver follows the native clipboard gate/publisher back to the save writer. Only
one gate read inside that publisher follows the module switch, including blocking copies when
off despite an enabled OS setting; no Secure setting is changed and
native notifications retain their policy. Targets use `DexRuntime.resolve` with SHA-256/schema
cache validation, cache-only startup replay and `prepareDexTargets` on misses. New/changed host
APKs retain native behavior until preparation finishes. Stable managed handles and the shared
SCREENSHOT settings group own hot replacement and live changes. `SCREENSHOT_APK` exercises real
bytecode, renamed, duplicate and disconnected save graphs; actual image paste remains manual.

`ScreenshotSaveDirectoryHooker` resolves the shared native Pictures/DCIM decision from both
filesystem and MediaStore insert paths. It redirects future screenshots to Pictures/Screenshots
without moving existing files; each AsyncTask save fixes its choice across path calculations.
It uses the same unified cache/preparation/managed-hook/settings lifecycle as clipboard copying.
Directory tests cover both storage paths, rename/ambiguity/missing-target rejection, per-save
consistency and legacy snapshot restoration. New files and MediaStore paths require device checks.

## HTML Viewer freeze and OTA notification replay

- **Purification & optimization → HTML Viewer** exposes a default-off Millet switch. The system-server hook resolves the final system-app decision from the `systemapp` reason, package operand and system-app control membership. It treats only HTML Viewer as eligible at that decision and leaves the surrounding Millet checks in place. The policy runs on the shared app UID. The dispatcher updates the hook slot without editing Millet lists or touching processes.
- **Replay the OTA Super Island** uses an authenticated Settings provider relay to reach the signature-protected HTML Viewer provider. HTML Viewer reads its native cached OTA response and invokes the stock notification publisher as the originating app. The original focus metadata, assets, channel, and tap destination come from that publisher. The command checks the cached system version and notification settings, and requires the Settings and HTML Viewer scopes. Navigation uses the shared app-specific Purification page shell.

## Camera profile access

- Camera config hooks install synchronously at `CameraApplicationInit` (after provider publication, before `Application.onCreate` builds the modes), and the device-mismatch gate inside the provider's own create. Both declare `DexRuntime.synchronousScan`. A warm start must never build the camera operand index (35k classes, 0.2-0.8 s on the install thread): every `CameraSemantics` lookup that reads bytecode goes through `cachedUnique`, `cachedMethods`, `cachedField` or `cachedValues`, and a cache hit is validated by reflection alone. `anchored(..., replay = ...)` separates a cheap signature check from a `shape` that reads code. Hooks that are not needed before the modes are built stay off that boundary: `CameraWatermarkHooker` (debug flag, cloud catalog filter, filter data, Leica hydration) installs through `prepareCachedDexTargets`, so a cold cache scans those on the worker and the hooks publish about 2 s later. A new direct `semantics.dex.*` query outside such a compute lambda brings the index back; `DexOperandIndex: loaded ... thread=main caller=...` names it.

- Camera profile access is shared through `CameraConfigAccess`; `CameraMasterLiveHooks` owns the donor/effect/focal/probe feature family. `MediaEditorWatermarkResolver` discovers/validates `WatermarkContract` targets before its parent installs them. `ImeRaiseController` owns keyboard padding/caption injection state and upgrade restoration.

## Default-browser redirection

One switch per host on `Route.DefaultBrowser`; each hooker is `WHEN_ENABLED` and refreshed
through `GATED_FEATURES`. `rules/shared/DefaultBrowserRedirect` decides and rewrites: only a
VIEW (or action-less) intent whose HTTP(S) data is pinned to a Xiaomi Browser package, or a
`mibrowser:…web_url=` link, is re-targeted to the resolved default browser (package set,
component cleared). No default browser, or one that cannot open the URL, keeps the host intent.
Every hook rewrites a host-built intent at its factory; there is no `startActivity` catch-all.
QSB is the one exception: it starts the default browser itself, because its launcher has no URL intent to rewrite.
- Settings main process: the static `(Context, Intent) -> Intent` helper behind "Manage Xiaomi
  router" (literals `com.android.browser` + `com.android.chrome`).
- Taplus (`com.miui.contentextension`): the static `(String) -> Intent` factory carrying the
  `mibrowser://home?origin=contentextension&web_url=` prefix.
- XiaoAi: screen recognition uses the `(String) -> Intent` factory with that prefix plus the
  browser literal; recommendation cards use the unique static `(String) -> Intent` with the
  browser literal and `VIEW`. Bubbles can also carry a ready-made intent URI that never passes
  the factory, so the bubble action's instance `(String) -> Intent` parser (literals
  `&innerApp=true` + `parseUri error `) is rewritten too: its result is what the action checks
  and starts. A `mibrowser` `web_url` without a scheme (screen text such as `www.example.com`)
  becomes `http://` only for a dotted host or IPv4. Each target is optional and must be unique.
- Mi Share: the receiver marks link shares with the Xiaomi Browser package. The static
  open-intent builder `(Context, FileInfo[], TapRecvData, MiShareTask, Z, Z) -> Intent` runs an
  availability check `(Context, Intent) -> Z` ("is intent available: ") before falling back to
  `market://`; the intent is re-targeted inside that check only while the builder runs, so the
  URL survives with or without Xiaomi Browser. `TapData`'s private `(Context, String)` icon
  loader receives the default browser package for a `TapRecvData` marked with a Xiaomi Browser.
  Icons are decided at receive time; earlier notifications keep theirs.
- Xiaomi Search (`com.android.quicksearchbox`, main process only): the browser-bound web searches
  (search box, home pull-down search, hot words, H5 results, `ACTION_SEARCH`) end in one static
  `(Context, Intent, String url, String query, HashMap) -> V` launcher. It has the literals
  `com.android.browser.fullsearch.FullSearchActivity` and `urlTemp`, and it wraps the
  already-filled engine URL as an `ACTION_SEARCH` extra for Xiaomi Browser's full-search activity.
  A before-hook starts `VIEW <url>` in the default browser instead (with `EXTRA_APPLICATION_ID`, so
  the tab is reused) and skips the launcher. The launcher's analytics extras are dropped with it.
  It stays native for a non-HTTP(S) URL, when the default browser is Xiaomi Browser, and when the
  start fails. QSB AI search goes to Xiaomi Browser's AI activity through a separate method and
  stays native. QSB's own `is_jump_browser` preference still decides whether a search leaves QSB at all.
  While a Xiaomi `uiMode` bit (`0x2000`) is set, the H5 keyboard button and local suggestions
  send `intent:#Intent;action=android.intent.action.WEB_SEARCH;package=com.android.browser;end`
  with only a query extra and no URL. That path stays native.
Research: `docs/apps/DEFAULT_BROWSER_REDIRECT_PLAN_20261128.md`.

## Xiaomi Search engines

`Route.XiaomiSearch` (Purification → Xiaomi Search, `XiaomiSearchPage` in `PurificationAppPage.kt`)
holds two switches for `com.android.quicksearchbox` (main process only), both `WHEN_ENABLED` and
refreshed through `GATED_FEATURES`.
- `QsbEngineHooker` adds the engines in `QsbExtraEngines` to the cloud engine list. Each scene
  (search box, hot list) is built by the only `(LinkedHashMap, List, int visibleCount, int sceneId,
  boolean)` constructor, called from the parser class that reads `homepageSearchEngineCount`. A
  before-hook inserts the engines into the map and the list after the visible host engines and
  raises the count, since the parser truncates the search-box list to it. Both scenes get them:
  hot-word searches switch scenes, and a missing engine falls back to the built-in template.
  Items are built through the `SearchEngineItem{...}` class's 10-argument constructor; its key
  field is the constructor's first field write. Keys other than `sogou` use an `ht_` prefix;
  `sogou` keeps the host's built-in switcher icon, the rest carry 64 px `data:` PNGs
  (`QsbEngineIcons`) that the host's Glide decodes offline. Install and retirement repost the
  engine provider's own parse task (static self-typed instance, Handler field, Runnable field of
  the `QSB.SearchEngineDataProvider` class), so a living host updates without a restart; nothing
  runs before the Application exists. Turning the switch off while an added engine is selected
  leaves the stored key unknown: searches use the host's built-in fallback template until the
  user picks an engine again.
- `QsbEngineRefreshHooker` answers "up to date" for the search-engine dataset only. All cloud
  datasets update through the versioned-data base's `(Context, boolean) -> boolean` method
  (literals `QSB.BasicVersionableData` + `Failed to update `); the engine dataset is the
  singleton returned by the static getter with the `QSB.SearchEngineVersionableData` lock
  literal. The host keeps its downloaded file, or `assets/websearch-default/searchengineNew.json`
  without one, and the server can no longer push `resetSearchEngineData`.


## XMSF focus authentication

`UnlockFocusAuthHooker` owns its hooks through WHEN_ENABLED and the shared live-settings
dispatcher in every XMSF process. Resolve the unique public final AuthError-to-Bundle
dispatch and deoptimize it plus the structural static (AuthSession, int, String)-to-Bundle
helper. Hosts with a unique no-argument success Bundle method retain that path.
On the supplied XMSF 7.6.0-C auth split (SHA-256
`b92fede4c66bc92b129f598f303eeb6f1ff30827e1c6236003bb05c521c33a6d`),
success is inlined in AuthManager.innerAuth. Resolve the unique instance Bundle and
IAuthServiceCallback fields by type, return result_code=0, result_msg=Auth is successful,
and the original request as result_auth_params, and deliver the same Bundle through
the callback's unique void(Bundle) method when present. Reject ambiguous contracts.
No living notification state is owned. Disable/reset removes the hook for future requests,
and hot reload/upgrade reinstalls it through BaseHooker. Existing failed notifications need
reposting by their app.
