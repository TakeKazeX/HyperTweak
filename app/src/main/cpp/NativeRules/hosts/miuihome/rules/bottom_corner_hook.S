// SPDX-License-Identifier: Apache-2.0
.text
.p2align 2

.macro corner_address reg, name
    adrp \reg, \name
    add \reg, \reg, :lo12:\name
.endm

// x16 holds the recognizer. Returns side in w16 and configured action in w17.
// Both sites execute after the host has qualified the touch as a bottom corner.
.macro read_corner_action
    sub sp, sp, #48
    stp q16, q17, [sp]
    mrs x17, nzcv
    str x17, [sp, #32]
    corner_address x17, hypertweak_corner_down_x
    ldr w17, [x17]
    ldr d16, [x16, x17]
    corner_address x17, hypertweak_corner_width
    ldr w17, [x17]
    // Compare twice the starting X with the live width. x16 is still the receiver.
    fadd d16, d16, d16
    ldr d17, [x16, x17]
    fcmp d16, d17
    cset w16, ge
    str w16, [sp, #40]
    add w16, w16, w16, lsl #1
    corner_address x17, hypertweak_corner_actions
    ldar w17, [x17]
    lsrv w17, w17, w16
    and w17, w17, #7
    ldr x16, [sp, #32]
    msr nzcv, x16
    ldr w16, [sp, #40]
    ldp q16, q17, [sp]
    add sp, sp, #48
.endm

.macro corner_check_ready stock
    corner_address x17, hypertweak_corner_installed
    ldar w17, [x17]
    cbz w17, \stock
    corner_address x17, hypertweak_corner_actions
    ldar w17, [x17]
    cbz w17, \stock
.endm

.global HyperTweakCornerAdmissionHook
.hidden HyperTweakCornerAdmissionHook
.type HyperTweakCornerAdmissionHook,%function
HyperTweakCornerAdmissionHook:
    bti c
    corner_check_ready .Ladmit_stock
    ldur x16, [x29, #-8]
    read_corner_action
    cbz w17, .Ladmit_stock
    tbz w17, #1, .Ladmit_check_search
    b .Laccepted
.Ladmit_check_search:
    // Action 1 is Off. Action 4 is Circle to Search.
    tbnz w17, #2, .Laccepted
    b .Lreject
.Ladmit_stock:
    tbz w0, #4, .Laccepted
.Lreject:
    add x0, x22, #0x30
    mov x15, x29
    ldp x29, x30, [x15], #16
    ret
.Laccepted:
    corner_address x16, hypertweak_corner_accept_pc
    ldr x16, [x16]
    br x16
.size HyperTweakCornerAdmissionHook, .-HyperTweakCornerAdmissionHook

.global HyperTweakCornerDispatchHook
.hidden HyperTweakCornerDispatchHook
.type HyperTweakCornerDispatchHook,%function
HyperTweakCornerDispatchHook:
    bti c
    mov x1, #2
    stur w1, [x3, #0x13] // invocation_type = Smi(1)
    mov x1, #0xa6
    corner_check_ready .Ldispatch
    // The serializer is two Dart frames below the tracking move. The
    // intermediate wrapper is synchronous and the recognizer spill is live.
    ldr x16, [x29]
    ldr x16, [x16]
    ldur x16, [x16, #-8]
    read_corner_action
    cbz w17, .Ldispatch
    mov x1, #0x5401
    movk x1, #0x48, lsl #16
    add x1, x1, x16
    lsl x1, x1, #1
.Ldispatch:
    stur w1, [x3, #0x17]
    corner_address x16, hypertweak_corner_dispatch_pc
    ldr x16, [x16]
    br x16
.size HyperTweakCornerDispatchHook, .-HyperTweakCornerDispatchHook
