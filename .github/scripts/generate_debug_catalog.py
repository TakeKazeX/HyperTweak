#!/usr/bin/env python3
"""Regenerate the reviewed debug inventory from typed setting reads; --check detects drift.
No runtime source parsing/reflection. Unresolved/context-dependent defaults stay explicitly unknown.
"""
import pathlib, re, sys
ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / 'app/src/main/kotlin/com/takekazex/hypertweak'
OUT = SRC / 'settings/contract/debug/DebugSettingsCatalog.kt'
keys = {}
for p in sorted((SRC/'settings/contract').glob('*Keys.kt')):
    for n, v in re.findall(r'const val (KEY_\w+) = "([^"$]+)"', p.read_text()):
        keys[p.stem+'.'+n] = v
for cls, n, val in [('IconTunerContract','KEY_POSITION','icon_tuner_position'),('IconTunerContract','KEY_POSITION_VALUES','icon_tuner_position_val'),('IconTunerContract','KEY_POSITION_REORDER','icon_tuner_position_reorder'),('IconTunerContract','KEY_LEFT_MODE','icon_left_container_mode'),('IconTunerContract','KEY_LEFT_KEYGUARD_CARRIER','icon_left_keyguard_carrier')]:
    keys[cls+'.'+n] = val
reads = {}
for p in sorted(SRC.rglob('*.kt')):
    if p == OUT: continue
    text = p.read_text()
    imports = {x.rsplit('.',1)[-1]:x for x in re.findall(r'^import ([\w.]+)$',text,re.M)}
    for m in re.finditer(r'\b(getBoolean|getInt|getFloat|getStringSet|getString|pref|backGestureBoolean)\(\s*((?:\w+Keys|IconTunerContract)\.\w+)\s*',text):
        method, key = m[1], m[2]
        if key not in keys: continue
        tail = text[m.end():]
        default = ''
        if tail.startswith(','):
            # Defaults used here are literals, constant references, or emptySet(); all other
            # expressions are intentionally rejected instead of guessed.
            dm = re.match(r',\s*("[^"\n]*"|true\b|false\b|-?\d+(?:\.\d+)?[fL]?\b|emptySet(?:<String>)?\(\)|[A-Za-z_]\w*(?:\.\w+)+)',tail)
            if not dm: continue
            default = dm[1]
        typ = method.removeprefix('get')
        if method == 'backGestureBoolean': typ = 'Boolean'
        if method == 'pref':
            if default in ('true','false'): typ = 'Boolean'
            elif default.startswith('"'): typ = 'String'
            elif default.startswith('emptySet'): typ = 'StringSet'
            elif re.fullmatch(r'-?\d+[f]?',default): typ = 'Float' if default.endswith('f') else 'Int'
            else: continue
        if not default:
            default = {'Boolean':'false','Int':'0','Float':'1f','String':'""','StringSet':'emptySet<String>()'}[typ]
        if '.' in default and re.match(r'[A-Za-z_]',default) and not default.startswith('emptySet'):
            head = default.split('.')[0]
            if head in imports: default = imports[head]+default[len(head):]
            elif (SRC/'settings/contract'/f'{head}.kt').exists(): default = 'com.takekazex.hypertweak.settings.contract.'+default
            else: continue
        # Prefer app UI's displayed defaults over lower-level fallback sentinel values.
        rank = 0 if '/ui/' in str(p) else 1
        if key not in reads or rank < reads[key][2]: reads[key] = (typ,default,rank)
# IconConfigDecoder is the source of truth for icon defaults. Retired keys are omitted:
# their persisted values are deliberately ignored after the signal-style reset.
icon_config = (SRC/'settings/contract/IconConfig.kt').read_text()
icon_defaults = {}
for key, value in re.findall(r'put\(((?:IconSettingsKeys|SystemUiSettingsKeys|PlatformSettingsKeys|IconTunerContract)\.KEY_\w+), ([^\n]+)\)', icon_config):
    if value in ('true', 'false'): typ = 'Boolean'
    elif value.startswith('"'): typ = 'String'
    elif value.startswith('emptySet'): typ = 'StringSet'
    elif value.endswith('f'): typ = 'Float'
    else: typ = 'Int'
    if value.startswith(('ControlCenterPrivacyPolicy.', 'IconTunerContract.', 'PrivacyIndicatorPolicy.')):
        value = 'com.takekazex.hypertweak.settings.contract.' + value
    icon_defaults[key] = (typ, value, -1)
reads.update(icon_defaults)
retired_icon_keys = {
    'KEY_ICON_HIDE_SIM_ONE', 'KEY_ICON_HIDE_SIM_TWO', 'KEY_ICON_HIDE_NON_DEFAULT_SIM',
    'KEY_ICON_HIDE_CARRIER_ONE', 'KEY_ICON_HIDE_CARRIER_TWO',
    'KEY_ICON_DUO_ENABLED', 'KEY_ICON_STACKED_ENABLED', 'KEY_ICON_LEFT_CONTAINER_ENABLED',
    'KEY_ICON_HIDE_SIM_AUTO', 'KEY_ICON_STACKED_TYPE_HIDE_WIFI', 'KEY_ICON_STACKED_TYPE_ROAMING',
    'KEY_ICON_HIDE_WIFI_TYPE', 'KEY_ICON_HIDE_CELLULAR_ROAM', 'KEY_ICON_HIDE_CELLULAR_ROAM_GLOBAL',
    'KEY_ICON_HIDE_CELLULAR_SMALL_ROAM', 'KEY_ICON_CELLULAR_TYPE_SINGLE_SWAP',
    'KEY_ICON_STACKED_ALPHA_FG', 'KEY_ICON_STACKED_ALPHA_BG', 'KEY_ICON_STACKED_ALPHA_ERROR',
    'KEY_ICON_STACKED_PADDING_START', 'KEY_ICON_STACKED_PADDING_END', 'KEY_ICON_STACKED_TYPE_SIZE',
    'KEY_ICON_STACKED_TYPE_WEIGHT', 'KEY_ICON_STACKED_TYPE_SINGLE_WEIGHT', 'KEY_ICON_STACKED_TYPE_WIDTH_CONDENSED',
    'KEY_ICON_STACKED_TYPE_PADDING_START', 'KEY_ICON_STACKED_TYPE_PADDING_END',
    'KEY_ICON_STACKED_TYPE_VERTICAL_OFFSET', 'KEY_ICON_STACKED_TYPE_FONT',
    'KEY_ICON_HIDE_PRIVACY'
}
for name in retired_icon_keys:
    keys.pop('IconSettingsKeys.' + name, None)

# Reviewed defaults for settings read through shared helper loops/migration readers.
# Missing app_blur_mode defaults to progressive (2) on OS4 (the default style) and uniform (1) on OS3.
reads['AppSettingsKeys.KEY_APP_BLUR_MODE'] = ('Int', 'com.takekazex.hypertweak.settings.contract.AppSettingsKeys.DEFAULT_APP_BLUR_MODE', 0)
# Missing display mode inherits the legacy boolean; the fresh-install default is off.
reads['SystemUiSettingsKeys.KEY_SLIDER_DISPLAY_MODE'] = ('Int', '0', 0)
# SliderPercentageTypography.read() reads through boolean/integer lambdas.
_slider_typography = 'com.takekazex.hypertweak.settings.contract.SliderPercentageTypography'
reads['SystemUiSettingsKeys.KEY_SLIDER_TYPOGRAPHY'] = ('Boolean', 'false', 0)
reads['SystemUiSettingsKeys.KEY_SLIDER_SIZE_PERCENT'] = ('Int', _slider_typography + '.DEFAULT_SIZE_PERCENT', 0)
reads['SystemUiSettingsKeys.KEY_SLIDER_WEIGHT'] = ('Int', _slider_typography + '.DEFAULT_WEIGHT', 0)
# Legacy switches still have executing readers through IconSettingsPreferencePolicy.
for key in keys:
    if key == 'MarketSettingsKeys.KEY_MARKET_DEFAULT_PAGE': reads[key] = ('Int','com.takekazex.hypertweak.settings.contract.MarketSettingsKeys.DEFAULT_PAGE_HOME',0)
    elif key.startswith('MarketSettingsKeys.KEY_MARKET_'): reads[key] = ('Boolean','false',0)
    if key.startswith('PackageManagerSettingsKeys.KEY_'): reads[key] = ('Boolean','false',0)
    if key.startswith('IconSettingsKeys.KEY_ICON_LEFT_'): reads.setdefault(key,('Boolean','false',0))
    if key.startswith('SystemUiSettingsKeys.KEY_CC_CORNER_') and key != 'SystemUiSettingsKeys.KEY_CC_CORNER_ENABLED': reads[key]=('Float','0f',0)
    if key.startswith('PlatformSettingsKeys.KEY_KEEP_') or key.endswith(('KEY_NATIVE_PHOTO_PICKER','KEY_NATIVE_FILE_PICKER')): reads.setdefault(key,('Boolean','false',0))
    if key in ('SystemUiSettingsKeys.KEY_HIDE_FINGERPRINT_AOD','SystemUiSettingsKeys.KEY_HIDE_FINGERPRINT_LOCKSCREEN','SystemUiSettingsKeys.KEY_HIDE_FINGERPRINT_APP_AUTH'): reads[key]=('Boolean','false',0)
    if key=='BackGestureKeys.KEY_BACK_GESTURE_ENABLED': reads[key]=('Boolean','false',0)
manual = {
 # Read through the Java SystemUI input policy and the shared back gesture snapshot.
 'PlatformSettingsKeys.KEY_CONTEXTUAL_SEARCH_HAPTICS':('Boolean','false'),
 'AppSettingsKeys.KEY_APP_SHORTCUTS':('StringSet','setOf("lsposed", "installerx", "dev_settings")'),
 'AppSettingsKeys.KEY_UPDATE_CHANNEL':('String','"stable"'),
 'AppSettingsKeys.KEY_UPDATE_CHECK_INTERVAL':('Int','0'),
 'AppSettingsKeys.KEY_UPDATE_PROXY_MODE':('String','"official"'),
 'IconSettingsKeys.KEY_ICON_STACKED_ALPHA_FG':('Float','1f'),
 'IconSettingsKeys.KEY_ICON_STACKED_ALPHA_BG':('Float','0.4f'),
 'IconSettingsKeys.KEY_ICON_STACKED_ALPHA_ERROR':('Float','0.4f'),
 'IconSettingsKeys.KEY_ICON_STACKED_PADDING_START':('Float','0f'),
 'IconSettingsKeys.KEY_ICON_STACKED_PADDING_END':('Float','0f'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_SIZE':('Float','13f'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_WEIGHT':('Int','400'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_SINGLE_WEIGHT':('Int','400'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_WIDTH_CONDENSED':('Boolean','false'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_PADDING_START':('Float','0f'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_PADDING_END':('Float','0f'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_VERTICAL_OFFSET':('Float','0f'),
 'IconSettingsKeys.KEY_ICON_STACKED_TYPE_FONT':('String','""'),
 'IconSettingsKeys.KEY_ICON_EXT_BLOCKED':('String','""'),
 'IconSettingsKeys.KEY_ICON_IGNORE_SYS_HIDE':('Boolean','false'),
 'IconTunerContract.KEY_POSITION':('Int','0'),
 'IconTunerContract.KEY_POSITION_VALUES':('StringSet','emptySet<String>()'),
 'IconTunerContract.KEY_POSITION_REORDER':('Boolean','false'),
 'IconTunerContract.KEY_LEFT_MODE':('Int','0'),
}
# Unused legacy artwork constants have no executing reader; never invent a default or
# advertise a supported write merely because an old key remains in the contract.
for k,(t,d) in manual.items():
    if k.startswith('IconSettingsKeys.KEY_ICON_STACKED_') and k not in reads:
        reads[k] = ('Unknown','null',0)
    else: reads.setdefault(k,(t,d,0))
lines = ['// Generated by .github/scripts/generate_debug_catalog.py; review helper overrides there.',
'package com.takekazex.hypertweak.settings.contract.debug', '',
'internal object DebugSettingsCatalog {', '    val entries: Map<String, DebugSetting> = listOf(']
for k,v in sorted(keys.items(),key=lambda kv:kv[1]):
    typ,default,_=reads.get(k,('Unknown','null',0))
    # Avoid inventing effective defaults for helper-only legacy artwork configuration.
    if k in manual and k.startswith('IconSettingsKeys.KEY_ICON_STACKED_') and k not in reads: default='null'
    if default == 'emptySet()': default='emptySet<String>()'
    if v == 'camera_legendary_moment_mode': default='"off"'
    if v == 'power_button_long_press_action': default='0'
    if 'util.logging.DebugLog.DEFAULT_LEVEL' in default: default='4'
    if 'presentation.icon.duo.DuoLayout.DEFAULT_ICON_SIZE_DP' in default: default='26'
    if v == 'icon_duo_margin_start_dp': typ,default='Float','com.takekazex.hypertweak.settings.contract.DuoSpacing.DEFAULT_MARGIN_START_DP'
    lines.append(f'        DebugSetting("{v}", "{typ}", {default}),')
# Dynamic slot family is bounded by the same host-independent slot contract used by the UI.
slot_policy=(SRC/'settings/contract/IconSlotPolicy.kt').read_text()
slot_block=slot_policy.split('val configurableSlots: List<String> = listOf(',1)[1].split(')',1)[0]
slot_constants=dict(re.findall(r'const val (SLOT_\w+) = "([\w_]+)"',slot_policy))
slot_block=re.sub(r'\b(SLOT_\w+)\b',lambda m:f'"{slot_constants[m[1]]}"',slot_block)
for slot in re.findall(r'"([\w_]+)"',slot_block): lines.append(f'        DebugSetting("icon_tuner_slot_{slot}", "Int", 0),')
lines += ['    ).associateBy { it.key }','}', '']
result='\n'.join(lines)
if '--check' in sys.argv:
    if not OUT.exists() or OUT.read_text()!=result: sys.exit('Debug settings catalog is stale; regenerate and review it')
else: OUT.write_text(result)
print(f'Debug catalog: {len(keys)} named settings plus slot family')
