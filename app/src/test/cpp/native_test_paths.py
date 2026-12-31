"""Explicit include paths shared by standalone native regression compilers."""

def native_include_flags(root):
    return [flag for directory in (root, *(root / name for name in
            ("platform", "dart", "host_runtime", "hosts/miuihome", "hosts/miuihome/resolver",
             "hosts/miuihome/rules", "hosts/miuihome/runtime", "hosts/miuihome/transport")))
            for flag in ("-I", str(directory))]


# Groups split out of the launcher entry TU, in their original source order.
ENTRY_GROUPS = ("transport/broadcast_bridge.cpp", "runtime/back_gesture_bridge.cpp",
                "runtime/return_home_preview.cpp", "runtime/input_hooks.cpp",
                "runtime/dart_state_hooks.cpp", "runtime/launcher_hooks.cpp")


def entry_source(entry):
    """The launcher entry's full source text: the entry TU (with any in-place
    `entry_*.inc` fragments expanded), the groups split out of it, then their internal
    header last, so a search for a definition never lands on its prototype first."""
    import re
    lines = []
    for line in entry.read_text().split("\n"):
        match = re.fullmatch(r'#include "(entry_\w+\.inc)"', line)
        lines.extend((entry.parent / match[1]).read_text().split("\n") if match else [line])
    for group in ENTRY_GROUPS:
        path = entry.parent / group
        if path.exists():
            lines.extend(path.read_text().split("\n"))
    lines.extend((entry.parent / "miui_home_hook_internal.h").read_text().split("\n"))
    return "\n".join(lines)
