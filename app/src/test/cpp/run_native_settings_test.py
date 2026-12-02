#!/usr/bin/env python3
"""Build and run the native settings table/record and legacy settings record tests with sanitizers."""
from pathlib import Path
import subprocess
import tempfile
from native_test_paths import native_include_flags

native = Path(__file__).resolve().parents[2] / 'main/cpp/NativeRules'
with tempfile.TemporaryDirectory(prefix='ht-native-settings-') as temporary:
    for name in ('native_settings', 'native_rule_settings_record', 'native_rule_settings_dispatch'):
        executable = Path(temporary) / name
        subprocess.run(['clang++', '-std=c++17', '-g', '-Wall', '-Wextra', '-Werror',
                        '-fsanitize=address,undefined', *native_include_flags(native),
                        str(Path(__file__).with_name(name + '_test.cpp')), '-o', str(executable)], check=True)
        subprocess.run([str(executable)], check=True)
print('Native settings table, record and dispatch tests passed.')
