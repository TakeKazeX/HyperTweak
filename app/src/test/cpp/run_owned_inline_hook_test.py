#!/usr/bin/env python3
"""Build and run the owned inline hook primitive tests with sanitizers."""
from pathlib import Path
import subprocess
import tempfile
from native_test_paths import native_include_flags

native = Path(__file__).resolve().parents[2] / 'main/cpp/NativeRules'
with tempfile.TemporaryDirectory(prefix='ht-owned-hook-') as temporary:
    executable = Path(temporary) / 'owned_inline_hook'
    subprocess.run(['clang++', '-std=c++17', '-g', '-Wall', '-Wextra', '-Werror',
                    '-fsanitize=address,undefined', *native_include_flags(native),
                    str(Path(__file__).with_name('owned_inline_hook_test.cpp')), '-o', str(executable)], check=True)
    subprocess.run([str(executable)], check=True)
