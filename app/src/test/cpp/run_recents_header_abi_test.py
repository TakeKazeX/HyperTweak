#!/usr/bin/env python3
"""Execute the production recents-header shim with Unicorn; no phone execution."""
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
scalars = ['requested', 'ready', 'row_cid', 'flexible_cid', 'flexible_child_field', 'main_field', 'start_pool',
           'empty_pool', 'center_count', 'center_slot', 'hits', 'hidden', 'centered', 'title_centered',
           'sizedbox_cid', 'sizedbox_width_field', 'double_cid', 'spacing_field']
NULL = 0x7000_0001          # x22: compressed null object
HEAP_HIGH = 0x1             # x28 low half: heap base upper bits
H = HEAP_HIGH << 32
ROW, FLEX, LIST, ARRAY, ENUM, OTHER, WIDGET, SIZEDBOX, DOUBLE = 0x1ee2, 0x1f8d, 0x55, 0x56, 0x2100, 0x2101, 0x2200, 0x1f64, 0x3e
SPACING, WIDTH = 0x2f, 0xf
SLOTS_FRAME = dict(card=(-0x90, -0x98), flight=(-0x50, -0x58))
GAP, ICON = 6.0, 32.0
MAIN, CHILD = 0x13, 0xb
POOL = 0x600000
SLOTS = dict(start=0x100, empty=0x108, end=0x110, center=0x118, foreign=0x120, smi=0x128)
RET = 0x700000


with tempfile.TemporaryDirectory(prefix='ht-recents-header-abi-') as directory:
    root = Path(directory)
    data = ['.bss', '.p2align 3']
    for n in scalars:
        data += [f'.global hypertweak_recents_header_{n}', f'.hidden hypertweak_recents_header_{n}',
                 f'hypertweak_recents_header_{n}: .zero 8']
    data += ['.global hypertweak_recents_header_center_pools', '.hidden hypertweak_recents_header_center_pools',
             'hypertweak_recents_header_center_pools: .zero 64']
    for n in ('card_slots', 'flight_slots'):
        data += [f'.global hypertweak_recents_header_{n}', f'.hidden hypertweak_recents_header_{n}',
                 f'hypertweak_recents_header_{n}: .zero 16']
    (root / 'data.S').write_text('\n'.join(data) + '\n')
    binary = root / 'shim.so'
    subprocess.run([a.compiler, '--target=aarch64-linux-android35', '-shared', '-nostdlib', '-Wl,--no-undefined',
                    str(native / 'hosts/miuihome/rules/recents_header_hook.S'), str(root / 'data.S'), '-o', str(binary)], check=True)
    with binary.open('rb') as f:
        elf = ELFFile(f)
        segments = [(s['p_vaddr'], s['p_memsz'], s.data()) for s in elf.iter_segments() if s['p_type'] == 'PT_LOAD']
        symbols = {s.name: s['st_value'] for s in elf.get_section_by_name('.symtab').iter_symbols()}
    base = 0x100000
    size = (max(va + n for va, n, _ in segments) + 4095) & ~4095

    def run(*, requested=1, ready=1, outer_cid=ROW, flex_cid=FLEX, inner_cid=ROW, inner_len=3, capacity=3,
            outer_len=1, main='start', candidates=('foreign', 'end', 'center'), cached=0, barrier=False,
            center_index=2, start_index=0, smi_child=False, keyed_empty=False, boxed_index=False, site='card', frame_gap=GAP, icon_size=ICON,
            gap_cid=SIZEDBOX, double_cid=DOUBLE):
        vm = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        vm.mem_map(base, size)
        for va, _, blob in segments:
            vm.mem_write(base + va, blob)
        vm.mem_map(0x200000, 0x20000)        # Dart stack
        vm.mem_map(POOL, 0x1000)             # object pool (x27)
        vm.mem_map(RET, 0x1000)
        vm.mem_map(H + 0x400000, 0x10000)    # compressed heap
        heap = H + 0x400000
        objects = iter(range(0x100, 0x8000, 0x80))

        def obj(cid, tag_byte=None):
            tag_byte = (0xff if barrier else 0) if tag_byte is None else tag_byte
            at = next(objects)
            vm.mem_write(heap + at, struct.pack('<Q', (cid << 12) | tag_byte))
            return heap + at + 1                       # tagged full pointer
        low = lambda ptr: ptr & 0xffffffff
        put32 = lambda ptr, off, value: vm.mem_write(ptr + off, struct.pack('<I', value & 0xffffffff))

        def enum(index):
            e = obj(ENUM)
            # Unboxed int64 index; a boxed layout puts a Smi and then _name there.
            vm.mem_write(e + 7, struct.pack('<II', index * 2, 0x1235) if boxed_index else struct.pack('<Q', index))
            return e
        pool = dict(start=enum(start_index), end=enum(1), center=enum(center_index), foreign=obj(OTHER) ,
                    empty=obj(WIDGET), smi=0x10)
        vm.mem_write(pool['foreign'] + 7, struct.pack('<Q', 2))  # index 2, but another class
        put32(pool['empty'], 7, 0x4242 if keyed_empty else NULL)  # Widget.key
        for name, value in pool.items():
            vm.mem_write(POOL + SLOTS[name], struct.pack('<Q', value))
        icon, title, lock = obj(WIDGET), obj(WIDGET), obj(WIDGET)
        gap_double = obj(double_cid); vm.mem_write(gap_double + 7, struct.pack('<d', GAP))
        gap = obj(gap_cid); put32(gap, WIDTH, low(gap_double))
        array = obj(ARRAY)
        put32(array, 0xb, capacity * 2)
        for i, child in enumerate((icon, gap, title)):
            put32(array, 0xf + 4 * i, low(child))
        inner_list = obj(LIST); put32(inner_list, 0xb, inner_len * 2); put32(inner_list, 0xf, low(array))
        inner = obj(inner_cid); put32(inner, CHILD, low(inner_list)); put32(inner, MAIN, low(pool['start']))
        vm.mem_write(inner + SPACING, struct.pack('<d', 0.0))
        flexible = obj(flex_cid); put32(flexible, CHILD, 0x10 if smi_child else low(inner))
        outer_array = obj(ARRAY); put32(outer_array, 0xb, 6)
        put32(outer_array, 0xf, low(flexible)); put32(outer_array, 0x13, low(lock))
        outer_list = obj(LIST); put32(outer_list, 0xb, outer_len * 2); put32(outer_list, 0xf, low(outer_array))
        outer = obj(outer_cid)
        put32(outer, MAIN, low(pool[main]))
        values = dict(requested=requested, ready=ready, row_cid=ROW, flexible_cid=FLEX, flexible_child_field=CHILD,
                      main_field=MAIN, start_pool=SLOTS['start'], empty_pool=SLOTS['empty'],
                      center_count=len(candidates), center_slot=cached, sizedbox_cid=SIZEDBOX,
                      sizedbox_width_field=WIDTH, double_cid=DOUBLE, spacing_field=SPACING)
        for n, value in values.items():
            vm.mem_write(base + symbols['hypertweak_recents_header_' + n], struct.pack('<Q', value))
        vm.mem_write(base + symbols['hypertweak_recents_header_center_pools'],
                     b''.join(struct.pack('<Q', SLOTS[c]) for c in candidates).ljust(64, b'\0'))
        for n, (g, i) in SLOTS_FRAME.items():
            vm.mem_write(base + symbols[f'hypertweak_recents_header_{n}_slots'], struct.pack('<qq', g, i))
        # Dart frame: x29 -> [saved fp, return address]; the builder's spilled gap/icon below it.
        frame = 0x211000
        vm.mem_write(frame, struct.pack('<QQ', 0x212340, RET))
        g, i = SLOTS_FRAME[site]
        vm.mem_write(frame + g, struct.pack('<d', frame_gap))
        vm.mem_write(frame + i, struct.pack('<d', icon_size))
        gpr = [UC_ARM64_REG_X0 + i for i in range(29)]
        fp = [UC_ARM64_REG_Q0 + i for i in range(32)]
        for i, reg in enumerate(gpr):
            vm.reg_write(reg, 0x500000 + i * 32)
        for i, reg in enumerate(fp):
            vm.reg_write(reg, (i + 1) * 0x123456789012345678901234567)
        vm.reg_write(UC_ARM64_REG_X0, outer)
        vm.reg_write(UC_ARM64_REG_X1, outer_list)
        vm.reg_write(UC_ARM64_REG_X22, NULL)
        vm.reg_write(UC_ARM64_REG_X27, POOL)
        # x28: write-barrier mask in the high half, heap base upper bits in the low half.
        vm.reg_write(UC_ARM64_REG_X28, ((0xff if barrier else 0) << 32) | HEAP_HIGH)
        vm.reg_write(UC_ARM64_REG_X29, frame)
        vm.reg_write(UC_ARM64_REG_X15, 0x210f00)
        vm.reg_write(UC_ARM64_REG_SP, 0x218000)
        before = {reg: vm.reg_read(reg) for reg in gpr + fp}
        entry = 'HyperTweakRecentsHeaderCardHook' if site == 'card' else 'HyperTweakRecentsHeaderFlightHook'
        vm.reg_write(UC_ARM64_REG_PC, base + symbols[entry])
        for _ in range(400):
            pc = vm.reg_read(UC_ARM64_REG_PC)
            if pc == RET:
                break
            vm.emu_start(pc, 0, count=1)
        else:
            raise AssertionError('no return')
        r32 = lambda ptr, off: struct.unpack('<I', vm.mem_read(ptr + off, 4))[0]
        state = dict(
            children=r32(outer, CHILD) == low(outer_list),
            main=next((k for k, v in pool.items() if k != 'smi' and low(v) == r32(outer, MAIN)), None),
            inner=[next((k for k, v in dict(icon=icon, gap=gap, title=title, empty=pool['empty']).items()
                         if low(v) == r32(array, 0xf + 4 * i)), None) for i in range(3)],
            inner_main=r32(inner, MAIN) == low(pool['start']),
            spacing=struct.unpack('<d', vm.mem_read(inner + SPACING, 8))[0],
            gap_width=struct.unpack('<d', vm.mem_read(gap_double + 7, 8))[0],
            slot=struct.unpack('<Q', vm.mem_read(base + symbols['hypertweak_recents_header_center_slot'], 8))[0])
        assert vm.reg_read(UC_ARM64_REG_X0) == outer
        assert vm.reg_read(UC_ARM64_REG_X15) == frame + 16 and vm.reg_read(UC_ARM64_REG_X29) == 0x212340
        assert vm.reg_read(UC_ARM64_REG_SP) == 0x218000
        for reg in [UC_ARM64_REG_X0 + i for i in range(8, 15)] + [UC_ARM64_REG_X0 + i for i in range(18, 29)]:
            assert vm.reg_read(reg) == before[reg], f'register {reg} clobbered'
        for reg in fp:
            assert vm.reg_read(reg) == before[reg], 'SIMD register clobbered'
        assert state['children'] and state['inner_main']
        return state

    stock = ['icon', 'gap', 'title']
    centred = ['icon', 'title', 'gap']
    def untouched_inner(s):
        return s['inner'] == stock and s['spacing'] == 0.0 and s['gap_width'] == GAP
    for kwargs in (dict(requested=0, candidates=()), dict(ready=0), dict(outer_cid=0x1234)):
        s = run(**kwargs); assert s['main'] == 'start' and untouched_inner(s), kwargs
    # Title centring on both builders: [icon, title, gap box as wide as the icon], spacing = gap.
    for site in ('card', 'flight'):
        s = run(requested=1, site=site)
        assert s['main'] == 'center' and s['inner'] == centred and s['slot'] == SLOTS['center'], site
        assert s['spacing'] == GAP and s['gap_width'] == ICON, site
    # Anything that does not prove the frame values only centres the whole group.
    for kwargs in (dict(frame_gap=4.5), dict(icon_size=0.0), dict(icon_size=-32.0), dict(icon_size=300.0),
                   dict(icon_size=float('nan')),
                   dict(gap_cid=0x1234), dict(double_cid=0x1234), dict(site='flight', frame_gap=7.0)):
        s = run(requested=1, **kwargs)
        assert s['main'] == 'center' and untouched_inner(s), kwargs
    s = run(requested=1, cached=SLOTS['center'], candidates=())
    assert s['main'] == 'center'
    s = run(requested=1, candidates=('foreign', 'end'))
    assert s['main'] == 'start' and s['slot'] == 0, 'no index-2 candidate of start class'
    s = run(requested=1, boxed_index=True)
    assert s['main'] == 'start', 'a Smi-boxed index layout is not center'
    s = run(requested=1, center_index=3)
    assert s['main'] == 'start'
    s = run(requested=1, main='end')
    assert s['main'] == 'end', 'a Row not aligned at start is left alone'
    s = run(requested=1, start_index=1)
    assert s['main'] == 'start', 'the start slot must hold index 0'
    s = run(requested=1, candidates=('smi', 'center'))
    assert s['main'] == 'center', 'a Smi pool slot is skipped'
    s = run(requested=2)
    assert s['main'] == 'start' and s['inner'] == ['empty', 'empty', 'title']
    s = run(requested=4)
    assert s['main'] == 'start' and s['inner'] == ['icon', 'empty', 'empty']
    # A hidden part leaves a single element to centre as a group.
    s = run(requested=3)
    assert s['main'] == 'center' and s['inner'] == ['empty', 'empty', 'title'] and s['spacing'] == 0.0
    s = run(requested=5, site='flight')
    assert s['main'] == 'center' and s['inner'] == ['icon', 'empty', 'empty'] and s['gap_width'] == GAP
    s = run(requested=7)
    assert s['main'] == 'center' and s['inner'] == ['empty', 'empty', 'empty']
    s = run(requested=7, outer_len=2)
    assert s['main'] == 'center' and s['inner'] == ['empty', 'empty', 'empty'], 'lock slot present'
    for kwargs in (dict(flex_cid=0x1234), dict(inner_cid=0x1234), dict(inner_len=2), dict(capacity=2),
                   dict(smi_child=True), dict(outer_len=0), dict(keyed_empty=True)):
        for mode in ((7,) if 'keyed_empty' in kwargs else (7, 1)):
            s = run(requested=mode, **kwargs)
            assert s['main'] == 'center' and untouched_inner(s), (mode, kwargs)
    s = run(requested=1, keyed_empty=True)
    assert s['inner'] == centred, 'title centring does not use the empty widget'
    for mode in (7, 1):
        s = run(requested=mode, barrier=True)
        assert s['main'] == 'start' and untouched_inner(s), 'barrier-needing stores are skipped'
    print('PASS recents header shim: card/flight entries, title centring (frame gap cross-check, icon bounds, gap box/Double class), stock store and frame pop, disabled/unready/foreign Row, center discovery '
          '(class, unboxed index, boxed layout, cache, Smi slot, non-start Row), hide icon/title/both with lock slot, Flexible/inner Row/'
          'length/capacity/Smi child/keyed empty rejection, write-barrier skip, register/SIMD/SP preservation')
