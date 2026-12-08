#!/usr/bin/env python3
"""Run the production bottom-corner Dart shims with synthetic ARM64 frames."""
import argparse
from pathlib import Path
import struct
import subprocess
import tempfile

from elftools.elf.elffile import ELFFile
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM
from unicorn.arm64_const import (
    UC_ARM64_REG_NZCV, UC_ARM64_REG_PC, UC_ARM64_REG_Q16, UC_ARM64_REG_Q17,
    UC_ARM64_REG_SP, UC_ARM64_REG_X0,
    UC_ARM64_REG_X3, UC_ARM64_REG_X15, UC_ARM64_REG_X22, UC_ARM64_REG_X28,
    UC_ARM64_REG_X29, UC_ARM64_REG_X30,
)


def run(segments, symbols, ready, packed, right, native_available, dispatch):
    vm = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    base = 0x100000
    span = (max(address + size for address, size, _ in segments) + 4095) & ~4095
    vm.mem_map(base, span)
    for address, _, data in segments:
        vm.mem_write(base + address, data)
    vm.mem_map(0x200000, 0x10000)
    vm.mem_map(0x300000, 0x1000)
    accepted, rejected, continued = 0x300000, 0x300004, 0x300008
    stack, frame, caller, recognizer = 0x20f000, 0x20e000, 0x20d000, 0x20c001

    def write(address, value):
        vm.mem_write(address, struct.pack('<Q', value))

    for name, value in {
        'actions': packed, 'installed': ready, 'down_x': 0x1b, 'width': 0x2f,
        'accept_pc': accepted, 'dispatch_pc': continued,
    }.items():
        write(base + symbols['hypertweak_corner_' + name], value)
    vm.mem_write(recognizer + 0x1b, struct.pack('<d', 983.0 if right else 17.0))
    vm.mem_write(recognizer + 0x2f, struct.pack('<d', 1000.0))
    tracking, arguments = 0x20b000, 0x20a001
    write(tracking - 8, recognizer)
    write(caller, tracking)
    write(frame - 8, recognizer)
    write(caller - 8, recognizer)
    write(frame, caller)
    write(frame + 8, rejected)

    null = 0x400000
    preserved = {
        UC_ARM64_REG_SP: stack, UC_ARM64_REG_NZCV: 0xa0000000,
        UC_ARM64_REG_Q16: 0x123456789abcdef01, UC_ARM64_REG_Q17: 0xfedcba9876543210,
        UC_ARM64_REG_X22: null, UC_ARM64_REG_X28: 1,
    }
    registers = {**preserved, UC_ARM64_REG_X29: frame, UC_ARM64_REG_X15: frame - 64,
                 UC_ARM64_REG_X30: 0x555000, UC_ARM64_REG_X3: arguments,
                 UC_ARM64_REG_X0: 0x346 if dispatch else null + (0x20 if native_available else 0x30)}
    for register, value in registers.items():
        vm.reg_write(register, value)
    symbol = 'HyperTweakCornerDispatchHook' if dispatch else 'HyperTweakCornerAdmissionHook'
    vm.reg_write(UC_ARM64_REG_PC, base + symbols[symbol])
    for _ in range(100):
        pc = vm.reg_read(UC_ARM64_REG_PC)
        if pc in (accepted, rejected, continued):
            break
        vm.emu_start(pc, 0, count=1)
    else:
        raise AssertionError('shim did not terminate')

    choice = (packed >> (3 if right else 0)) & 7 if ready else 0
    for register, value in preserved.items():
        assert vm.reg_read(register) == value, (register, value)
    if dispatch:
        assert pc == continued
        trigger = 83 if choice == 0 else 0x485401 + right
        assert vm.reg_read(UC_ARM64_REG_X0) == 0x346
        assert vm.reg_read(UC_ARM64_REG_X3) == arguments
        assert vm.mem_read(arguments + 0x13, 8) == struct.pack('<II', 1 << 1, trigger << 1)
        assert vm.reg_read(UC_ARM64_REG_X29) == frame
    else:
        allowed = native_available if choice == 0 else choice >= 2
        assert pc == (accepted if allowed else rejected), (packed, right, native_available)
        assert vm.reg_read(UC_ARM64_REG_X29) == (frame if allowed else caller)
        assert vm.reg_read(UC_ARM64_REG_X15) == (frame - 64 if allowed else frame + 16)


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('compiler')
args = parser.parse_args()
native = Path(__file__).resolve().parents[4] / 'app/src/main/cpp/NativeRules'
with tempfile.TemporaryDirectory(prefix='ht-corner-abi-') as directory:
    path = Path(directory)
    names = ['actions', 'installed', 'down_x', 'width', 'accept_pc', 'dispatch_pc']
    (path / 'globals.S').write_text('.bss\n.p2align 3\n' + ''.join(
        f'.global hypertweak_corner_{name}\n.hidden hypertweak_corner_{name}\n'
        f'hypertweak_corner_{name}: .zero 8\n' for name in names))
    binary = path / 'shim.so'
    subprocess.run([args.compiler, '--target=aarch64-linux-android36', '-shared', '-nostdlib',
                    '-Wl,--no-undefined', str(native / 'hosts/miuihome/rules/bottom_corner_hook.S'),
                    str(path / 'globals.S'), '-o', str(binary)], check=True)
    with binary.open('rb') as stream:
        elf = ELFFile(stream)
        segments = [(s['p_vaddr'], s['p_memsz'], s.data()) for s in elf.iter_segments() if s['p_type'] == 'PT_LOAD']
        symbols = {s.name: s['st_value'] for s in elf.get_section_by_name('.symtab').iter_symbols()}
    for ready in (False, True):
        for left in range(5):
            for right in range(5):
                for side in (False, True):
                    for available in (False, True):
                        for dispatch in (False, True):
                            run(segments, symbols, ready, left | (right << 3), side, available, dispatch)
print('PASS: both native shims, all action pairs, sides, host availability, install gate and Dart frame/FP preservation')
