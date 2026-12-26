#!/usr/bin/env python3
"""Check each displaced title load with its stock, match and miss paths."""
from pathlib import Path
import argparse
import struct
import subprocess
import tempfile

from elftools.elf.elffile import ELFFile
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM, UC_HOOK_CODE
from unicorn.arm64_const import *

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("compiler")
args = parser.parse_args()
rules = Path(__file__).resolve().parents[2] / "main/cpp/NativeRules/hosts/miuihome/rules"
symbols = ["hypertweak_title_field", "hypertweak_title_active", "hypertweak_title_next"]
with tempfile.TemporaryDirectory(prefix="ht-title-abi-") as tmp:
    stub = Path(tmp) / "stub.S"
    binary = Path(tmp) / "shim.so"
    stub.write_text(".text\n.global HyperTweakTitleAliasApply\n.hidden HyperTweakTitleAliasApply\n"
                    "HyperTweakTitleAliasApply: ret\n.bss\n.p2align 3\n" +
                    "".join(f".global {s}\n.hidden {s}\n{s}: .zero 24\n" for s in symbols))
    subprocess.run([args.compiler, "--target=aarch64-linux-android35", "-shared", "-nostdlib",
                    "-Wl,--no-undefined", rules / "title_alias_hook.S", stub, "-o", binary], check=True)
    with binary.open("rb") as file:
        elf = ELFFile(file)
        loads = [(s["p_vaddr"], s.data()) for s in elf.iter_segments() if s["p_type"] == "PT_LOAD"]
        addresses = {s.name: 0x100000 + s["st_value"] for s in elf.get_section_by_name(".symtab").iter_symbols()}


def run(index, active, result):
    vm = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    vm.mem_map(0x100000, 0x20000)
    for va, blob in loads:
        vm.mem_write(0x100000 + va, blob)
    vm.mem_map(0x200000, 0x20000)
    vm.mem_map(0x300000, 0x1000)
    vm.mem_map(0x400000, 0x1000)
    fp, controller = 0x210000, 0x300001
    target = 0x400000 + index * 16
    vm.mem_write(addresses[symbols[0]], struct.pack("<I", 0x53))
    vm.mem_write(addresses[symbols[1]], struct.pack("<I", active))
    vm.mem_write(addresses[symbols[2]] + index * 8, struct.pack("<Q", target))
    vm.mem_write(fp - 24, struct.pack("<Q", controller))
    vm.mem_write(fp - 48, struct.pack("<Q", 123))
    vm.mem_write(controller + 0x53, struct.pack("<I", 0x4567))
    expected = {UC_ARM64_REG_X0 + i: 0x123 + i for i in range(29)}
    expected.update({UC_ARM64_REG_X29: fp, UC_ARM64_REG_X30: 0xabcd, UC_ARM64_REG_SP: 0x20c000,
                     UC_ARM64_REG_X15: fp - 0x78, UC_ARM64_REG_X28: 0xf000000000000009,
                     UC_ARM64_REG_NZCV: 0xb0000000, UC_ARM64_REG_FPCR: 0x02000000, UC_ARM64_REG_FPSR: 0x10})
    expected.update({UC_ARM64_REG_Q0 + i: (i << 96) | (i + 9) for i in range(32)})
    for reg, value in expected.items():
        vm.reg_write(reg, value)
    calls = []

    def callback(vm, addr, size, context):
        calls.append(addr)
        assert vm.reg_read(UC_ARM64_REG_SP) % 16 == 0
        assert [vm.reg_read(UC_ARM64_REG_X0 + i) for i in range(5)] == [
            controller, expected[UC_ARM64_REG_X27], expected[UC_ARM64_REG_X28],
            expected[UC_ARM64_REG_X22], expected[UC_ARM64_REG_X26]]
        for i in range(19):
            vm.reg_write(UC_ARM64_REG_X0 + i, 0xdead)
        for i in range(32):
            vm.reg_write(UC_ARM64_REG_Q0 + i, 0xdead)
        for reg in (UC_ARM64_REG_NZCV, UC_ARM64_REG_FPCR, UC_ARM64_REG_FPSR):
            vm.reg_write(reg, 0)
        vm.reg_write(UC_ARM64_REG_X0, result)

    apply = addresses["HyperTweakTitleAliasApply"]
    vm.hook_add(UC_HOOK_CODE, callback, begin=apply, end=apply)
    vm.emu_start(addresses["HyperTweakTitle" + ("Text", "Shadow", "Wrapper")[index]], target, count=200)
    assert len(calls) == active and vm.reg_read(UC_ARM64_REG_PC) == target
    value = result if active and result else 0x900004567
    expected[UC_ARM64_REG_X0 + (4, 1, 0)[index]] = controller
    expected[UC_ARM64_REG_X0 + (5, 0, 1)[index]] = value
    expected[UC_ARM64_REG_X16] = target
    if index == 0:
        expected[UC_ARM64_REG_X6] = 123
    else:
        assert struct.unpack("<Q", vm.mem_read(fp - 56, 8))[0] == value
    for reg, wanted in expected.items():
        assert vm.reg_read(reg) == wanted, (index, reg, vm.reg_read(reg), wanted)


for site in range(3):
    run(site, 0, 0xabc001)
    run(site, 1, 0)
    run(site, 1, 0xabc001)
print("Title alias ABI passed (3 sites, disabled/miss/match).")
