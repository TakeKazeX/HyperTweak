"""Explicit include paths shared by standalone native regression compilers."""

def native_include_flags(root):
    return [flag for directory in (root, *(root / name for name in
            ("platform", "dart", "host_runtime", "hosts/miuihome", "hosts/miuihome/resolver",
             "hosts/miuihome/rules", "hosts/miuihome/runtime", "hosts/miuihome/transport")))
            for flag in ("-I", str(directory))]
