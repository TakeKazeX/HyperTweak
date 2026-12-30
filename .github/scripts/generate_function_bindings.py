"""Join typed preference contracts to Compose search destinations. Called by generate_search_index."""
from pathlib import Path
import re

SRC = Path(__file__).resolve().parents[2] / 'app/src/main/kotlin/com/takekazex/hypertweak'
OUT = SRC / 'app/functions/FunctionBindings.kt'
KEY = r'\b(\w+)\.(KEY_\w+)\b'
# Custom editors and callback-only rows do not carry a local preference binding.
EXPLICIT = {
    'aod_icons_percent_position_title': 'aod_percent_position',
    'appearance_ui_style': 'app_ui_style',
    'appearance_bottom_bar_style': 'floating_bar_style',
    'appearance_interface_scale': 'page_scale',
    'appearance_color_style': 'theme_palette_style',
    'appearance_accent_color': 'theme_seed_color',
    'app_volume_percent_color_title': 'systemui_volume_app_volume_percent_color',
    'back_indicator_style_title': 'hyperos_indicator_style',
    'camera_unlock_legendary_moment_title': 'camera_legendary_moment_mode',
    'cc_tile_message_duration_title': 'systemui_control_center_tile_message_duration_ms',
    'charging_interval_title': 'lockscreen_charging_detail_interval_ms',
    'desktop_icon_override': 'home_icon_size_percent',
    'desktop_icon_theme_color': 'home_icon_theme_color',
    'fullscreen_back_behavior_title': 'fullscreen_direct_back',
    'haptic_feedback_effect_title': 'hyperos_indicator_haptics',
    'icon_battery_style_percent': 'systemui_cc_battery_percent_style',
    'icon_duo_size': 'icon_duo_size',
    'icon_net_speed_threshold': 'icon_net_speed_slow_threshold_kb',
    'icon_notification_max_value': 'statusbar_notif_icon_max',
    'ime_raise_style_title': 'aosp_ime_raise_style',
    'ime_left_key': 'aosp_ime_nav_bar_start',
    'ime_right_key': 'aosp_ime_nav_bar_end',
    'notification_icon_threshold_title': 'notification_icon_filter_mode',
    'phrase_ime_history_title': 'phrase_allow_ime_history',
    'phrase_unlock_title': 'phrase_unlock_limits',
    'phrase_clipboard_limits_title': 'phrase_clipboard_limits',
    'phrase_clipboard_count': 'phrase_clipboard_count',
    'phrase_clipboard_retention': 'phrase_clipboard_days',
    'power_save_auto_threshold_title': 'battery_auto_power_save_threshold',
    'security_center_battery_health_algorithm': 'securitycenter_battery_health_algorithm',
    'security_center_dock_predictions': 'securitycenter_dock_predict_limit',
    'settings_media_card_carousel_title': 'media_card_carousel_style',
    'settings_recents_hide_status_bar_title': 'launcher_recents_hide_status_bar',
    'slider_percentage_color': 'systemui_control_center_slider_same_percentage_style_enabled',
    'tweaks_power_button_action_title': 'power_button_long_press_action',
    'volume_key_step_title': 'volume_key_step_count',
    **{'cc_size_' + name: 'systemui_control_center_size_' + name
       for name in ('media', 'device', 'brightness', 'volume')},
}
EXTRA = {}
# The card or group a row outside the search index sits in; AppFunctions show it in the row's path.
GROUPS = {}


def helper_rows(route, tab, page, pairs, group=None):
    for title, key in pairs.items():
        if group:
            GROUPS[title] = group
        EXPLICIT[title] = key
        EXTRA[title] = (route, tab, page, None)


helper_rows('HtmlViewer', -1, 'html_viewer_section', {'html_viewer_millet_title': 'html_viewer_millet'})
helper_rows('Market', -1, 'market_title', {
    'market_tab_' + tab: 'market_hide_tab_' + tab for tab in
    'home game rank software agent assemble quick_game short_play mine'.split()}, 'market_tabs')
helper_rows('IconTuner', 1, 'icon_page_title', {
    'icon_sim_visibility_one': 'icon_sim_one_visibility',
    'icon_sim_visibility_two': 'icon_sim_two_visibility',
    'icon_sim_visibility_non_default': 'icon_non_default_sim_visibility',
}, 'icon_sim_visibility_title')
helper_rows('IconTuner', 1, 'icon_page_title', {
    'icon_type_size': 'icon_tuner_type_size_percent',
    'icon_type_weight': 'icon_tuner_type_weight',
    **{'icon_type_margin_' + side: 'icon_cellular_type_margin_' + side + '_dp' for side in ('start', 'end')},
    'icon_stacked_type_gap': 'icon_stacked_type_gap_dp',
}, 'icon_cellular_type_title')
helper_rows('IconTuner', 1, 'icon_page_title', {
    'icon_stacked_signal_weight': 'icon_tuner_stacked_weight',
    'icon_stacked_size': 'icon_stacked_size_percent',
    **{'icon_' + k: 'icon_' + k + '_dp' for k in
       'stacked_vertical_offset stacked_bar_gap stacked_margin_start stacked_margin_end'.split()},
}, 'icon_signal_style')
helper_rows('IconTuner', 1, 'icon_page_title', {
    'icon_duo_margin_start': 'icon_duo_margin_start_dp',
    **{f'icon_duo_{k}_scale': f'icon_duo_{k}_scale' for k in 'ring wifi cellular type dots airplane battery percent'.split()},
}, 'icon_duo_title')
GROUPS.update({k: 'icon_duo_title' for k in ('icon_duo_size', 'icon_duo_cellular_style', 'icon_duo_dual_dots',
    'icon_duo_expanded', 'icon_duo_expanded_signal_style', 'icon_duo_top_percent', 'icon_duo_click_expand')})
helper_rows('IconTuner', 2, 'icon_page_title', {
    'icon_wifi_padding_' + side: 'icon_tuner_wifi_padding_' + side + '_val' for side in ('start', 'end')}, 'icon_wifi_title')
helper_rows('IconTuner', 0, 'icon_page_title', {
    'icon_left_' + k: 'icon_left_' + k for k in 'zen volume hotspot alarm_clock location bluetooth nfc vpn headset'.split()}, 'icon_left_container_title')
helper_rows('IconTuner', 3, 'icon_page_title', {
    'icon_left_airplane': 'icon_left_airplane', 'icon_slot_rotation_lock': 'icon_left_rotation_lock',
    'icon_slot_network_speed': 'icon_left_network_speed'}, 'icon_left_container_title')
helper_rows('IconTuner', 3, 'icon_page_title', {
    'icon_net_speed_text_size': 'icon_net_speed_text_size_percent', 'icon_net_speed_weight': 'icon_net_speed_weight',
    'icon_net_speed_row_spacing': 'icon_net_speed_row_spacing_percent'},'icon_net_speed_title')
helper_rows('PrivacyIndicator', -1, 'settings_privacy_indicator', {
    'icon_cc_privacy_' + k: 'systemui_cc_privacy_' + k for k in ('icon_size', 'text_size', 'offset')})
helper_rows('ControlCenterCorner', -1, 'tweaks_cc_corner_enabled_title', {
    f'tweaks_cc_corner_{k}_title': f'systemui_control_center_corner_{k}_dp'
    for k in ('card', 'slider', 'tile', 'media', 'device')})
helper_rows('NotificationHeader', -1, 'notification_header_title', {
    'notification_header_time_scale': 'notification_header_time_scale'})


def generate_bindings(funcs, targets, pages, entries, close, string_arg, section_of, check):
    constants = {(p.stem, n): v for p in (SRC / 'settings/contract').glob('*.kt')
                 for n, v in re.findall(r'const val (KEY_\w+) = "([^"$]+)"', p.read_text())}
    catalog = (SRC / 'settings/contract/debug/DebugSettingsCatalog.kt').read_text()
    known = set(re.findall(r'DebugSetting\("([^"]+)"', catalog))
    titles = {row[4] for row in entries}
    strings = {name for p in (SRC.parents[3] / 'res/values').glob('*.xml')
               for name in re.findall(r'<string name="(\w+)"', p.read_text())}
    links, extras, labels, groups = {}, dict(EXTRA), {}, {}
    app_state = (SRC / 'ui/app/AppSettingsState.kt').read_text()
    persisted = {var: constants.get((owner, field)) for var, owner, field in re.findall(
        r'\bvar (\w+) by persisted\(' + KEY, app_state)}
    for name, (_, start, end, text) in funcs.items():
        dest = targets.get(name, set())
        if len(dest) != 1:
            continue
        route, tab = next(iter(dest))
        page = pages.get((route, tab)) or pages.get((route, -1))
        body = text[start:end]
        aliases = {alias: cls for cls, alias in re.findall(r'import [\w.]+\.(\w+) as (\w+)', text)}

        def keys(snippet):
            return {constants.get((aliases.get(c, c), n)) for c, n in re.findall(KEY, snippet)} & known

        variables = {}
        for m in re.finditer(r'\b(?:var|val)\s+(\w+)\s+(?:by|=)\s*(?:rememberStoredSetting|rememberFreeformSetting|remember|persisted)\s*([({])', body):
            bound = keys(body[m.end():close(body, m.end()-1)])
            if len(bound) == 1:
                variables[m[1]] = next(iter(bound))
        for call in re.finditer(r'\b(SwitchPreference|OverlayDropdownPreference|AppDropdownPreference|GlassSliderPreference|TunerSwitch|TunerSlider|FreeformSwitch|option|TypographySlider|BottomTextSwitch|ChargingFieldSwitch)\s*\(', body):
            a = call.end()-1
            b = close(body, a)
            args = body[a+1:b]
            title = string_arg(body, a, b, 'title')
            summary = string_arg(body, a, b, 'summary')
            if not title and call[1] in ('TunerSwitch', 'TunerSlider', 'FreeformSwitch', 'option'):
                resources = re.findall(r'R\.string\.(\w+)', args)
                if not resources:
                    continue
                title, summary = resources[0], next(iter(resources[1:]), None)
            if not title:
                continue
            options = re.search(r'\bitems\s*=\s*listOf\(', args)
            if options and re.search(r'\bonSelectedIndexChange\s*=\s*\{\s*[\w.]+\s*=\s*it\s*\}', args):
                content = args[options.end():close(args, options.end()-1)]
                values = re.findall(r'stringResource\(\s*(?:id\s*=\s*)?R\.string\.(\w+)\)', content)
                if values and len(values) == content.count('stringResource('):
                    labels[title] = values
            bit = re.search(r'\b(LockscreenBottomTextOptions\.CATEGORY_\w+|LockscreenChargingOptions\.FIELD_\w+)', args)
            if bit:
                links.setdefault(title, set()).add(bit[1])
                continue
            trailing = re.match(r'\s*\{', body[b+1:])
            if trailing:
                args += body[b+1:close(body, b+trailing.end())+1]
            bound = keys(args)
            read = re.search(r'\b(?:checked|selectedIndex|value)\s*=\s*(appSettings\.)?(\w+)', args)
            if read:
                source = (persisted if read[1] else variables).get(read[2])
                if source:
                    bound = {source}
            if len(bound) != 1:
                continue
            key = next(iter(bound))
            links.setdefault(title, set()).add(key)
            if title not in titles and page:
                extras[title] = (route, tab, page, summary)
                section = section_of(text, start + call.start(), start)
                if section:
                    groups[title] = section

    mapped = {title: next(iter(binding)) for title, binding in links.items() if len(binding) == 1}
    conflicts = {title for title in mapped.keys() & EXPLICIT.keys() if mapped[title] != EXPLICIT[title]}
    if conflicts:
        raise SystemExit(f'Check AppFunctions overrides for {sorted(conflicts)}')
    mapped.update(EXPLICIT)
    groups.update(GROUPS)
    bits = {v for v in mapped.values() if v.startswith(('LockscreenBottomTextOptions.', 'LockscreenChargingOptions.'))}
    assert not set(mapped.values()) - known - bits, set(mapped.values()) - known - bits
    assert not set(mapped) - titles - set(extras), set(mapped) - titles - set(extras)
    lines = ['// Generated by .github/scripts/generate_search_index.py; do not edit.',
             'package com.takekazex.hypertweak.app.functions', '',
             'import com.takekazex.hypertweak.R',
             'import com.takekazex.hypertweak.settings.contract.LockscreenBottomTextOptions',
             'import com.takekazex.hypertweak.settings.contract.LockscreenChargingOptions',
             'import com.takekazex.hypertweak.ui.page.Route',
             'import com.takekazex.hypertweak.ui.search.SearchEntry', '',
             'internal val functionKeys = mapOf(']
    for title, key in sorted(mapped.items()):
        if key not in bits:
            lines.append(f'    R.string.{title} to "{key}",')
    lines.extend([')', '', 'internal val functionBits = mapOf('])
    for title, key in sorted(mapped.items()):
        if key in bits:
            base = 'lockscreen_bottom_text_mask' if '.CATEGORY_' in key else 'lockscreen_charging_detail_fields'
            lines.append(f'    R.string.{title} to ("{base}" to {key}),')
    lines.extend([')', '', 'internal val functionLabels = mapOf('])
    for title, values in sorted(labels.items()):
        if title in mapped:
            options = ', '.join('R.string.' + value for value in values)
            lines.append(f'    R.string.{title} to listOf({options}),')
    lines.extend([')', '', 'internal val functionGroups = mapOf('])
    for title, group in sorted(groups.items()):
        if title in mapped:
            lines.append(f'    R.string.{title} to R.string.{group},')
    lines.extend([')', '', 'internal val functionExtras = listOf('])
    for title, (route, tab, page, summary) in sorted(extras.items()):
        if title not in mapped or title in titles:
            continue
        summary = summary or next((name for name in (title + '_summary', title.removesuffix('_title') + '_summary')
                                   if name in strings), None)
        detail = f'R.string.{summary}' if summary else '0'
        lines.append(f'    SearchEntry(Route.{route}, {tab}, R.string.{page}, 0, R.string.{title}, {detail}),')
    result = '\n'.join(lines + [')', ''])
    if check:
        if not OUT.exists() or OUT.read_text() != result:
            raise SystemExit('AppFunctions bindings are stale; regenerate the search index')
    else:
        OUT.write_text(result)
    print(f'AppFunctions: {len(set(mapped.values()))} named keys linked to settings rows')
