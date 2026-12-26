#!/usr/bin/env python3
"""Resolve the launcher title reads and exercise the runtime against a fake Dart heap."""
import argparse
import subprocess
import tempfile
from pathlib import Path
from native_test_paths import native_include_flags

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("snapshot", type=Path)
parser.add_argument("--compiler", default="clang++")
args = parser.parse_args()
native = Path(__file__).resolve().parents[2] / "main/cpp/NativeRules"
with tempfile.TemporaryDirectory(prefix="ht-title-") as temporary:
    binary = Path(temporary) / "alias"
    subprocess.run([args.compiler, "-std=c++17", "-Wall", "-Wextra", "-Werror", "-O1",
                    "-fsanitize=address,undefined", *native_include_flags(native),
                    Path(__file__).with_name("title_alias_target_test.cpp"),
                    native / "dart/dart_image.cpp", native / "dart/dart_target_spec.cpp",
                    native / "hosts/miuihome/resolver/dart_targets.cpp", "-o", binary], check=True)
    subprocess.run([binary, args.snapshot.resolve(strict=True)], check=True)
