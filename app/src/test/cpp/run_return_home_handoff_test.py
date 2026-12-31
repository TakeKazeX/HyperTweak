#!/usr/bin/env python3
"""Exercise the shared return-home handoff, pose and preview session state machines."""
from pathlib import Path
import subprocess
import tempfile
from native_test_paths import native_include_flags

native = Path(__file__).resolve().parents[2] / "main/cpp/NativeRules"
with tempfile.TemporaryDirectory(prefix="ht-return-home-handoff-") as temp:
    binary = Path(temp) / "test"
    subprocess.run(["clang++", "-std=c++17", "-Wall", "-Wextra", "-Werror", "-fsanitize=address,undefined",
                    *native_include_flags(native), str(Path(__file__).with_name("return_home_handoff_test.cpp")),
                    "-o", str(binary)], check=True)
    subprocess.run([str(binary)], check=True)
