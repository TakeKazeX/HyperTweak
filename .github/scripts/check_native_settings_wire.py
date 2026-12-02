#!/usr/bin/env python3
"""Check that SystemUI's native settings carrier matches the launcher's settings table.

The Kotlin publisher (NativeRuleStatePublisher) and the launcher payload's
settings table (launcher_rule_table.cpp, kSettings) are built from different
module versions at runtime, so the extra names and their types are a wire
contract. A drifted name is silently read as "absent" by the payload.
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
TABLE = ROOT / "app/src/main/cpp/NativeRules/hosts/miuihome/rules/launcher_rule_table.cpp"
PUBLISHER = ROOT / "app/src/main/kotlin/com/takekazex/hypertweak/hook/nativebridge/NativeRuleStatePublisher.kt"
SNAPSHOT = ROOT / "app/src/main/kotlin/com/takekazex/hypertweak/hook/nativebridge/NativeRuleStateSnapshot.kt"
# Carrier extras that are transport metadata, not settings.
TRANSPORT = {"hypertweak_rule_schema", "hypertweak_rule_revision"}


def native_settings(text):
    rows = re.findall(r'\{k\w+,\s*"\w+",\s*"(hypertweak_rule_\w+)",\s*T::k(Bool|Int32),\s*(true|false)', text)
    return {extra: ("Boolean" if kind == "Bool" else "Int", required == "true") for extra, kind, required in rows}


def kotlin_types(text):
    types = dict(re.findall(r"\bval (\w+): (Boolean|Int)\b", text))
    for name, kind in re.findall(r"\bval (\w+): (Boolean|Int) get\(\)", text):
        types[name] = kind
    return types


def published(text, types):
    extras = {}
    for extra, field in re.findall(r'putExtra\("(hypertweak_rule_\w+)",\s*(?:snapshot\.(\w+)|\d+|revision)\)', text):
        if extra in TRANSPORT:
            continue
        extras[extra] = types.get(field)
    return extras


def main():
    native = native_settings(TABLE.read_text())
    types = kotlin_types(SNAPSHOT.read_text())
    sent = published(PUBLISHER.read_text(), types)
    errors = []
    if len(native) < 10:
        errors.append(f"parsed only {len(native)} settings from {TABLE.name}; update this checker")
    for extra in sorted(set(native) - set(sent)):
        errors.append(f"{extra}: in the launcher table but never published by SystemUI")
    for extra in sorted(set(sent) - set(native)):
        errors.append(f"{extra}: published by SystemUI but unknown to the launcher table")
    for extra in sorted(set(native) & set(sent)):
        if sent[extra] != native[extra][0]:
            errors.append(f"{extra}: launcher reads {native[extra][0]}, SystemUI sends {sent[extra]}")
    if errors:
        print("Native settings wire contract mismatch:")
        for error in errors:
            print(f"  - {error}")
        return 1
    print(f"Native settings wire contract matches ({len(native)} settings).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
