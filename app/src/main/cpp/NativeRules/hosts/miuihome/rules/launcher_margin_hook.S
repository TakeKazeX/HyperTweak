// SPDX-License-Identifier: Apache-2.0
// Launcher layout margins (see launcher_margin_rule.cpp). Only x16 (Dart TMP)
// and d31 (Dart VTMP) are clobbered beyond the host's own registers; nothing is
// allocated and Dart is never called. Zero offsets reproduce the host exactly.
//
// hypertweak_launcher_margin layout:
//   0 top  8 lift (>= 0)  16 padding backup  24 drop (<= 0)  32 Dock resume
//   40 last host Dock margin (diagnostics)
.text
.p2align 2
// PhoneCellSizeHandler.calVariableValues builds the grid padding:
//   d7 (extra top space)    feeds fadd d8, d6, d7 -> padding.top (workspace)
//   d1 (Dock bottom margin) feeds fneg d6, d1     -> padding.bottom
// Lifting the Dock here also shrinks the workspace above it. Continues in the
// LSPosed backup, which replays the displaced position-independent words.
.global HyperTweakLauncherMarginTopHook
.hidden HyperTweakLauncherMarginTopHook
.type HyperTweakLauncherMarginTopHook, %function
HyperTweakLauncherMarginTopHook:
    bti c
    adrp x16, hypertweak_launcher_margin
    add x16, x16, :lo12:hypertweak_launcher_margin
    ldr d31, [x16, #0]
    fadd d7, d7, d31
    ldr d31, [x16, #8]
    fadd d1, d1, d31
    ldr x16, [x16, #16]
    br x16
.size HyperTweakLauncherMarginTopHook, .-HyperTweakLauncherMarginTopHook

// GridController.hotSeatsMarginBottom returns |padding.bottom| + screenMargin,
// so a negative padding offset would flip the Dock back up. Lowering is applied
// to the getter result instead and held at zero; the workspace is untouched.
// Replaces the window `ldur d1, [x29, #-0x10]; fadd d2, d1, d0; mov v0, v2;
// mov x15, x29` and resumes at the host epilogue that follows it.
.global HyperTweakLauncherMarginDockHook
.hidden HyperTweakLauncherMarginDockHook
.type HyperTweakLauncherMarginDockHook, %function
HyperTweakLauncherMarginDockHook:
    bti c
    ldur d1, [x29, #-0x10]
    fadd d2, d1, d0
    adrp x16, hypertweak_launcher_margin
    add x16, x16, :lo12:hypertweak_launcher_margin
    str d2, [x16, #40]
    ldr d31, [x16, #24]
    fadd d2, d2, d31
    fmov d31, xzr
    fmaxnm d2, d2, d31
    mov v0.16b, v2.16b
    mov x15, x29
    ldr x16, [x16, #32]
    br x16
.size HyperTweakLauncherMarginDockHook, .-HyperTweakLauncherMarginDockHook
