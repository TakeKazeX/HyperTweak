#!/usr/bin/env python3
"""Execute the production workspace-loop shim with Unicorn; no phone execution."""
import argparse
import itertools
import math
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
cells = ['requested', 'ready', 'min_field', 'viewport_field', 'velocity_field', 'activity_field',
         'drag_cid', 'overscrolls', 'loops', 'position_cid', 'native_return', 'target_return',
         'overscroll_fraction', 'velocity_fraction']
NULL = 0x7000_0001          # x22: compressed null object
HEAP = 0x1                  # x28: nonzero heap base, compressed pointers carry the low half
H = HEAP << 32
DRAG, HOLD, POSITION, OTHER = 0x138c, 0x138b, 0x18d4, 0x1400
NATIVE, TARGET = 0x300000, 0x300004
FIELDS = dict(min=0x2f, max=0x33, pixels=0x3f, viewport=0x43, velocity=0x17, activity=0x67)


def f64(value):
    return struct.unpack('<Q', struct.pack('<d', value))[0]


def d_of(vm, reg):
    return struct.unpack('<d', struct.pack('<Q', vm.reg_read(reg) & (2**64 - 1)))[0]


with tempfile.TemporaryDirectory(prefix='ht-workspace-loop-abi-') as directory:
    root = Path(directory)
    (root / 'data.S').write_text('.bss\n.p2align 3\n' + '\n'.join(
        f'.global hypertweak_workspace_loop_{n}\n.hidden hypertweak_workspace_loop_{n}\n'
        f'hypertweak_workspace_loop_{n}: .zero 8' for n in cells))
    binary = root / 'shim.so'
    subprocess.run([a.compiler, '--target=aarch64-linux-android35', '-shared', '-nostdlib', '-Wl,--no-undefined',
                    str(native / 'hosts/miuihome/rules/workspace_loop_hook.S'), str(root / 'data.S'), '-o', str(binary)], check=True)
    with binary.open('rb') as f:
        elf = ELFFile(f)
        segments = [(s['p_vaddr'], s['p_memsz'], s.data()) for s in elf.iter_segments() if s['p_type'] == 'PT_LOAD']
        symbols = {s.name: s['st_value'] for s in elf.get_section_by_name('.symtab').iter_symbols()}
    base = 0x100000
    size = (max(va + n for va, n, _ in segments) + 4095) & ~4095

    def run(*, requested=1, ready=1, pixels=3800.0, maximum=3600.0, minimum=0.0, viewport=1200.0,
            velocity=0.0, activity=DRAG, position=POSITION, null_min=False, null_viewport=False,
            null_velocity=False, nzcv=0, shift=0):
        vm = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        vm.mem_map(base, size)
        for va, _, data in segments:
            vm.mem_write(base + va, data)
        vm.mem_map(0x200000, 0x20000)        # Dart stack / thread
        vm.mem_map(0x300000, 0x1000)         # continuations
        vm.mem_map(H + 0x400000, 0x10000)    # compressed heap
        fields = {k: v + (shift if k in ('min', 'max', 'pixels', 'viewport', 'activity') else 0)
                  for k, v in FIELDS.items()}
        values = dict(requested=requested, ready=ready, min_field=fields['min'], viewport_field=fields['viewport'],
                      velocity_field=fields['velocity'], activity_field=fields['activity'], drag_cid=DRAG,
                      position_cid=POSITION, native_return=NATIVE, target_return=TARGET,
                      overscroll_fraction=f64(0.12), velocity_fraction=f64(1.0))
        for n, value in values.items():
            vm.mem_write(base + symbols['hypertweak_workspace_loop_' + n], struct.pack('<Q', value))
        heap = H + 0x400000
        objects = iter(range(0x1000, 0x8000, 0x100))

        def box(value):
            at = next(objects)
            vm.mem_write(heap + at + 8, struct.pack('<d', value))
            return (0x400000 + at + 1) & 0xffffffff
        pos = heap + 0x8001                   # tagged position, full pointer
        ctx = heap + 0x9001
        vm.mem_write(pos - 1, struct.pack('<Q', position << 12))
        ref = lambda null, value: NULL if null else box(value)
        vm.mem_write(pos + fields['min'], struct.pack('<I', ref(null_min, minimum)))
        vm.mem_write(pos + fields['max'], struct.pack('<I', box(maximum)))
        vm.mem_write(pos + fields['pixels'], struct.pack('<I', box(pixels)))
        vm.mem_write(pos + fields['viewport'], struct.pack('<I', ref(null_viewport, viewport)))
        if activity is None:
            vm.mem_write(pos + fields['activity'], struct.pack('<I', NULL))
        else:
            act = next(objects)
            vm.mem_write(heap + act, struct.pack('<Q', activity << 12))
            vm.mem_write(pos + fields['activity'], struct.pack('<I', 0x400000 + act + 1))
        vm.mem_write(ctx + fields['velocity'], struct.pack('<I', ref(null_velocity, velocity)))
        gpr = [UC_ARM64_REG_X0 + i for i in range(29)] + [UC_ARM64_REG_X29, UC_ARM64_REG_X30]
        fp = [UC_ARM64_REG_Q0 + i for i in range(32)]
        for i, reg in enumerate(gpr):
            vm.reg_write(reg, 0x500000 + i * 32)
        for i, reg in enumerate(fp):
            vm.reg_write(reg, (i + 1) * 0x123456789012345678901234567)
        vm.reg_write(UC_ARM64_REG_X0, ctx)
        vm.reg_write(UC_ARM64_REG_X1, pos)
        vm.reg_write(UC_ARM64_REG_X22, NULL)
        vm.reg_write(UC_ARM64_REG_X28, HEAP)
        vm.reg_write(UC_ARM64_REG_Q0, f64(pixels))
        vm.reg_write(UC_ARM64_REG_Q1, f64(maximum))
        vm.reg_write(UC_ARM64_REG_SP, 0x210000)
        vm.reg_write(UC_ARM64_REG_X15, 0x211000)
        vm.reg_write(UC_ARM64_REG_NZCV, nzcv)
        vm.reg_write(UC_ARM64_REG_FPCR, 0)
        before = {reg: vm.reg_read(reg) for reg in gpr + fp}
        memory = bytes(vm.mem_read(heap, 0x10000))
        vm.reg_write(UC_ARM64_REG_PC, base + symbols['HyperTweakWorkspaceLoopHook'])
        for _ in range(128):
            pc = vm.reg_read(UC_ARM64_REG_PC)
            if pc in (NATIVE, TARGET):
                break
            vm.emu_start(pc, 0, count=1)
        else:
            raise AssertionError('no continuation')
        assert bytes(vm.mem_read(heap, 0x10000)) == memory, 'heap written'
        assert vm.reg_read(UC_ARM64_REG_SP) == 0x210000
        return vm, before, pos

    scratch = {UC_ARM64_REG_X16, UC_ARM64_REG_X17, UC_ARM64_REG_Q2, UC_ARM64_REG_Q3, UC_ARM64_REG_Q4}

    def preserved(vm, before, changed):
        for reg, value in before.items():
            if reg in scratch:
                continue
            expected = changed.get(reg, value)
            assert vm.reg_read(reg) == expected, (reg, hex(vm.reg_read(reg)), hex(expected))

    cases = 0
    # Stock path below/at maxScrollExtent (and NaN): replay the minScrollExtent load.
    for pixels, maximum, shift, nzcv in itertools.product([10.0, 3600.0, math.nan], [3600.0], [0, 8], [0, 0xf0000000]):
        vm, before, pos = run(pixels=pixels, maximum=maximum, shift=shift, nzcv=nzcv)
        assert vm.reg_read(UC_ARM64_REG_PC) == NATIVE
        compressed = struct.unpack('<I', vm.mem_read(pos + FIELDS['min'] + shift, 4))[0]
        preserved(vm, before, {UC_ARM64_REG_X2: compressed + H})
        expected = 0x30000000 if math.isnan(pixels) else (0x60000000 if pixels == maximum else 0x80000000)
        assert vm.reg_read(UC_ARM64_REG_NZCV) >> 28 == expected >> 28
        cases += 1

    # Past the last page: (setting overrides, expected loop).
    matrix = [
        (dict(), True),
        (dict(shift=8), True),
        (dict(minimum=-120.0), True),
        (dict(activity=HOLD), False),
        (dict(requested=0), False),
        (dict(ready=0), False),
        (dict(position=OTHER), False),
        (dict(activity=None), False),
        (dict(activity=OTHER), False),       # idle/ballistic: host relayout
        (dict(null_viewport=True), False),
        (dict(null_min=True), False),
        (dict(pixels=3600.0 + 143.0), False),                    # just under 0.12 * 1200
        (dict(pixels=3600.0 + 144.0), True),                     # exactly the threshold
        (dict(pixels=3630.0, velocity=1200.0), True),            # short flick
        (dict(pixels=3630.0, velocity=1199.0), False),
        (dict(pixels=3630.0, velocity=-5000.0), False),          # reverse
        (dict(pixels=3630.0, velocity=math.nan), False),
        (dict(pixels=3630.0, null_velocity=True), False),
        (dict(pixels=3630.0, viewport=math.nan, velocity=1e9), False),
        (dict(pixels=math.inf), True),
    ]
    for overrides, loop in matrix:
        for nzcv in [0, 0xa0000000]:
            vm, before, _ = run(nzcv=nzcv, **overrides)
            assert vm.reg_read(UC_ARM64_REG_PC) == TARGET, overrides
            target = d_of(vm, UC_ARM64_REG_Q1)
            minimum = overrides.get('minimum', 0.0)
            assert target == (minimum if loop else overrides.get('maximum', 3600.0)), (overrides, target)
            changed = {UC_ARM64_REG_Q1: vm.reg_read(UC_ARM64_REG_Q1)} if loop else {}
            # The upper half of q1 is architecturally zeroed by the scalar load.
            preserved(vm, before, changed)
            cases += 1
print(f'PASS {cases} production-shim cases: stock replay/NZCV, enable/ready, position class, '
      'drag-only (hold/ballistic/idle/null rejected) activity, overscroll and fling thresholds, NaN/inf, null boxes, shifted fields, '
      'compressed heap and GPR/SIMD/SP preservation')
