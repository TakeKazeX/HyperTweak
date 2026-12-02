#!/usr/bin/env python3
"""Execute the production badge-colour shim with Unicorn; no phone execution.

The shim replaces the Color.withAlpha tail. Off the badge call site it must behave exactly like
the stock tail. On it, HyperTweakBadgeColorApply (here a stub that records its arguments and then
clobbers every caller-saved register, NZCV and FPSR) must see (color, caller fp, x27, x28, x22),
run on a 16-byte aligned native stack, and every Dart register must come back intact.
"""
import argparse
from pathlib import Path
import struct
import subprocess
import tempfile
from elftools.elf.elffile import ELFFile
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM
from unicorn.arm64_const import *

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('compiler')
a = p.parse_args()
native = Path(__file__).resolve().parents[4] / 'app/src/main/cpp/NativeRules'

STUB = r'''
.text
.p2align 2
.global HyperTweakBadgeColorApply
.hidden HyperTweakBadgeColorApply
.type HyperTweakBadgeColorApply, %function
HyperTweakBadgeColorApply:
    adrp x9, record
    add x9, x9, :lo12:record
    stp x0, x1, [x9]
    stp x2, x3, [x9, #16]
    mov x10, sp
    stp x4, x10, [x9, #32]
    ldr x10, [x9, #48]
    add x10, x10, #1
    str x10, [x9, #48]
''' + ''.join(f'    movz x{r}, #0xdead\n' for r in range(19) if r != 9) + \
    ''.join(f'    movi v{r}.16b, #0xa5\n' for r in list(range(8)) + list(range(16, 32))) + r'''
    movz x9, #0xf000, lsl #16
    msr nzcv, x9
    mov x9, #0x9f
    msr fpsr, x9
    movz x9, #0xdead
    ret
.bss
.p2align 3
.global record
.hidden record
record: .zero 64
.global hypertweak_badge_color_consume
.hidden hypertweak_badge_color_consume
hypertweak_badge_color_consume: .zero 8
'''

CONSUME = 0x700040
POOL, HEAP, NULL = 0x600000, 0x0000_0001_0000_0000, 0x7000_0001

with tempfile.TemporaryDirectory(prefix='ht-badge-color-abi-') as directory:
    root = Path(directory)
    (root / 'stub.S').write_text(STUB)
    binary = root / 'shim.so'
    subprocess.run([a.compiler, '--target=aarch64-linux-android35', '-shared', '-nostdlib', '-Wl,--no-undefined',
                    str(native / 'hosts/miuihome/rules/badge_color_hook.S'), str(root / 'stub.S'), '-o', str(binary)], check=True)
    with binary.open('rb') as f:
        elf = ELFFile(f)
        segments = [(s['p_vaddr'], s['p_memsz'], s.data()) for s in elf.iter_segments() if s['p_type'] == 'PT_LOAD']
        symbols = {s.name: s['st_value'] for s in elf.get_section_by_name('.symtab').iter_symbols()}
    base = 0x100000
    size = (max(va + n for va, n, _ in segments) + 4095) & ~4095

    def run(ret, ready=CONSUME):
        vm = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        vm.mem_map(base, size)
        for va, _, blob in segments:
            vm.mem_write(base + va, blob)
        vm.mem_map(0x200000, 0x20000)   # Dart stack (x15) and native stack (sp)
        vm.mem_map(0x700000, 0x1000)    # return targets
        vm.mem_map(0x300000, 0x1000)    # the fresh Color
        vm.mem_write(base + symbols['hypertweak_badge_color_consume'], struct.pack('<Q', ready))
        vm.reg_write(UC_ARM64_REG_CPACR_EL1, 3 << 20)
        color = 0x300001
        caller_fp, frame = 0x212340, 0x211000
        vm.mem_write(frame, struct.pack('<QQ', caller_fp, ret))   # withAlpha's saved fp/lr
        regs = {}
        for i in range(29):
            regs[i] = 0x1000 + i * 0x11
        regs.update({0: color, 15: frame, 22: NULL, 27: POOL, 28: HEAP >> 32})
        for i, v in regs.items():
            vm.reg_write(UC_ARM64_REG_X0 + i, v)
        vm.reg_write(UC_ARM64_REG_X29, frame)
        vm.reg_write(UC_ARM64_REG_X30, 0xbad)
        vm.reg_write(UC_ARM64_REG_SP, 0x21f000)
        for r in range(32):
            vm.reg_write(UC_ARM64_REG_Q0 + r, (0x0123456789abcdef << 64) | (r * 0x1111))
        vm.reg_write(UC_ARM64_REG_D2, struct.unpack('<Q', struct.pack('<d', 0.5))[0])
        vm.reg_write(UC_ARM64_REG_NZCV, 0x6000_0000)
        vm.reg_write(UC_ARM64_REG_FPCR, 0x0200_0000)
        vm.reg_write(UC_ARM64_REG_FPSR, 0x10)
        vm.emu_start(base + symbols['HyperTweakBadgeColorHook'], ret, count=600)
        record = struct.unpack('<8Q', vm.mem_read(base + symbols['record'], 64))
        out = {i: vm.reg_read(UC_ARM64_REG_X0 + i) for i in range(29)}
        q = [vm.reg_read(UC_ARM64_REG_Q0 + r) for r in range(32)]
        return vm, regs, out, q, record, frame, caller_fp, color

    def check_tail(vm, regs, out, q, frame, caller_fp, color, *, clobbered):
        # Stock tail: blue stored, frame popped, every other register untouched.
        assert struct.unpack('<d', vm.mem_read(color + 0x1f, 8))[0] == 0.5
        assert out[15] == frame + 0x10 and vm.reg_read(UC_ARM64_REG_X29) == caller_fp
        for i in range(29):
            if i not in (15,) + clobbered:
                assert out[i] == regs[i], (i, hex(out[i]), hex(regs[i]))
        assert q[2] & 0xffffffffffffffff == struct.unpack('<Q', struct.pack('<d', 0.5))[0]
        assert all(q[r] == (0x0123456789abcdef << 64) | (r * 0x1111) for r in range(32) if r != 2)
        assert vm.reg_read(UC_ARM64_REG_SP) == 0x21f000
        assert vm.reg_read(UC_ARM64_REG_FPCR) == 0x0200_0000

    # Any other caller: one compare, no call. Only the scratch x16 and the flags change.
    vm, regs, out, q, record, frame, fp, color = run(0x700080)
    assert record[6] == 0
    check_tail(vm, regs, out, q, frame, fp, color, clobbered=(16,))
    assert vm.reg_read(UC_ARM64_REG_PC) == 0x700080
    # Not ready (0): the badge return address never matches.
    vm, regs, out, q, record, frame, fp, color = run(CONSUME, ready=0)
    assert record[6] == 0
    # The badge call site: the callback sees its arguments and every register survives it.
    vm, regs, out, q, record, frame, fp, color = run(CONSUME)
    assert record[6] == 1
    assert record[:5] == (color, fp, regs[27], regs[28], regs[22]), [hex(v) for v in record[:5]]
    assert record[5] % 16 == 0 and record[5] < 0x21f000
    check_tail(vm, regs, out, q, frame, fp, color, clobbered=(16,))
    assert vm.reg_read(UC_ARM64_REG_NZCV) == 0x6000_0000 and vm.reg_read(UC_ARM64_REG_FPSR) == 0x10
    assert vm.reg_read(UC_ARM64_REG_X30) == CONSUME
print('badge colour shim ABI: stock tail off-site, full register/flag/FP-status preservation around the callback')
