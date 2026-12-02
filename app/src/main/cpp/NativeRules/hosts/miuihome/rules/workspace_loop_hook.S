// SPDX-License-Identifier: Apache-2.0
// Replaces `fcmp d0, d1; b.gt <target>; ldur w2, [x1, #min]; add x2, x2, x28, lsl #32`
// in the workspace physics' out-of-range spring. x0 is the simulation context
// (boxed velocity), x1 the scroll position, d0 its pixels, d1 its
// maxScrollExtent. Past the last page the stock target is maxScrollExtent; this shim substitutes minScrollExtent (the first page) only
// for a page position whose current activity is a drag (the user release) and whose
// overscroll, or forward fling velocity, reaches its fraction of the viewport.
// Every other case continues exactly as the stock code. Clobbers x16/x17, d2-d4
// and NZCV; the host writes each again before reading it (Dart saves no FPU
// register across the spring calls that follow). Two diagnostic counters are
// owned by the Dart UI thread that runs this code.
.text
.p2align 2
.macro LOADX reg, symbol
    adrp \reg, \symbol
    add \reg, \reg, :lo12:\symbol
    ldar \reg, [\reg]
.endm
.macro COUNT symbol
    adrp x16, \symbol
    add x16, x16, :lo12:\symbol
    ldr x17, [x16]
    add x17, x17, #1
    str x17, [x16]
.endm
.macro LOADW reg, xreg, symbol
    adrp \xreg, \symbol
    add \xreg, \xreg, :lo12:\symbol
    ldar \reg, [\xreg]
.endm
.global HyperTweakWorkspaceLoopHook
.hidden HyperTweakWorkspaceLoopHook
.type HyperTweakWorkspaceLoopHook, %function
HyperTweakWorkspaceLoopHook:
    bti c
    fcmp d0, d1
    b.gt 1f
    // Stock path below maxScrollExtent: the stolen minScrollExtent load.
    LOADX x16, hypertweak_workspace_loop_min_field
    ldr w2, [x1, x16]
    add x2, x2, x28, lsl #32
    LOADX x16, hypertweak_workspace_loop_native_return
    br x16
1:
    COUNT hypertweak_workspace_loop_overscrolls
    LOADW w16, x16, hypertweak_workspace_loop_requested
    cbz w16, 9f
    LOADW w16, x16, hypertweak_workspace_loop_ready
    cbz w16, 9f
    // Only the page position class carries the decoded activity field.
    ldur x16, [x1, #-1]
    ubfx x16, x16, #12, #20
    LOADX x17, hypertweak_workspace_loop_position_cid
    cmp x16, x17
    b.ne 9f
    // A host relayout (screen removed, rotation, edit-mode fraction) runs
    // with an idle, hold or ballistic activity; only a drag release may loop.
    LOADX x17, hypertweak_workspace_loop_activity_field
    ldr w16, [x1, x17]
    add x16, x16, x28, lsl #32
    cmp w16, w22
    b.eq 9f
    ldur x16, [x16, #-1]
    ubfx x16, x16, #12, #20
    LOADX x17, hypertweak_workspace_loop_drag_cid
    cmp x16, x17
    b.ne 9f
    LOADX x17, hypertweak_workspace_loop_viewport_field
    ldr w16, [x1, x17]
    add x16, x16, x28, lsl #32
    cmp w16, w22
    b.eq 9f
    ldur d3, [x16, #7]
    fsub d2, d0, d1
    adrp x17, hypertweak_workspace_loop_overscroll_fraction
    ldr d4, [x17, :lo12:hypertweak_workspace_loop_overscroll_fraction]
    fmul d4, d4, d3
    fcmp d2, d4
    // Unordered compares as not-greater-or-equal: NaN geometry never loops.
    b.ge 3f
    // A short forward flick overscrolls little under the bounce friction.
    LOADX x17, hypertweak_workspace_loop_velocity_field
    ldr w16, [x0, x17]
    add x16, x16, x28, lsl #32
    cmp w16, w22
    b.eq 9f
    ldur d2, [x16, #7]
    adrp x17, hypertweak_workspace_loop_velocity_fraction
    ldr d4, [x17, :lo12:hypertweak_workspace_loop_velocity_fraction]
    fmul d4, d4, d3
    fcmp d2, d4
    b.lt 9f
3:
    LOADX x17, hypertweak_workspace_loop_min_field
    ldr w16, [x1, x17]
    add x16, x16, x28, lsl #32
    cmp w16, w22
    b.eq 9f
    ldur d1, [x16, #7]
    COUNT hypertweak_workspace_loop_loops
9:
    LOADX x16, hypertweak_workspace_loop_target_return
    br x16
.size HyperTweakWorkspaceLoopHook, .-HyperTweakWorkspaceLoopHook
.section .note.GNU-stack,"",%progbits
