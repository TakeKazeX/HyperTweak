// SPDX-License-Identifier: Apache-2.0
// Replaces the Color.withAlpha tail
//   stur d2, [x0, #0x1f]; mov x15, x29; ldp x29, x30, [x15], #0x10; ret
// x0 is the Color that withAlpha has just allocated and filled. The stock words run
// first; after the frame pop x29 is the caller's frame and x30 its return address.
// Only a return into MessageDecorationBox._buildDecoration's virtual withAlpha call
// takes the slow path: every Dart and native register, NZCV and FPCR/FPSR are saved
// and HyperTweakBadgeColorApply(color, caller fp, pool, x28, null) may rewrite the
// fresh Color's r/g/b. It never calls into Dart, allocates, or keeps a heap pointer.
// Every other caller of withAlpha pays one load and one compare.
.text
.p2align 2
.global HyperTweakBadgeColorHook
.hidden HyperTweakBadgeColorHook
.type HyperTweakBadgeColorHook, %function
HyperTweakBadgeColorHook:
    bti c
    stur d2, [x0, #0x1f]
    mov x15, x29
    ldp x29, x30, [x15], #0x10
    adrp x16, hypertweak_badge_color_consume
    add x16, x16, :lo12:hypertweak_badge_color_consume
    ldar x16, [x16]
    cmp x30, x16
    b.eq 1f
    ret
1:
    sub sp, sp, #800
    stp x0, x1, [sp, #0]
    stp x2, x3, [sp, #16]
    stp x4, x5, [sp, #32]
    stp x6, x7, [sp, #48]
    stp x8, x9, [sp, #64]
    stp x10, x11, [sp, #80]
    stp x12, x13, [sp, #96]
    stp x14, x15, [sp, #112]
    stp x16, x17, [sp, #128]
    stp x18, x19, [sp, #144]
    stp x20, x21, [sp, #160]
    stp x22, x23, [sp, #176]
    stp x24, x25, [sp, #192]
    stp x26, x27, [sp, #208]
    stp x28, x29, [sp, #224]
    str x30, [sp, #240]
    stp q0, q1, [sp, #256]
    stp q2, q3, [sp, #288]
    stp q4, q5, [sp, #320]
    stp q6, q7, [sp, #352]
    stp q8, q9, [sp, #384]
    stp q10, q11, [sp, #416]
    stp q12, q13, [sp, #448]
    stp q14, q15, [sp, #480]
    stp q16, q17, [sp, #512]
    stp q18, q19, [sp, #544]
    stp q20, q21, [sp, #576]
    stp q22, q23, [sp, #608]
    stp q24, q25, [sp, #640]
    stp q26, q27, [sp, #672]
    stp q28, q29, [sp, #704]
    stp q30, q31, [sp, #736]
    mrs x16, nzcv
    str x16, [sp, #768]
    mrs x16, fpcr
    str x16, [sp, #776]
    mrs x16, fpsr
    str x16, [sp, #784]
    mov x1, x29
    mov x2, x27
    mov x3, x28
    mov x4, x22
    bl HyperTweakBadgeColorApply
    ldr x16, [sp, #768]
    msr nzcv, x16
    ldr x16, [sp, #776]
    msr fpcr, x16
    ldr x16, [sp, #784]
    msr fpsr, x16
    ldp q0, q1, [sp, #256]
    ldp q2, q3, [sp, #288]
    ldp q4, q5, [sp, #320]
    ldp q6, q7, [sp, #352]
    ldp q8, q9, [sp, #384]
    ldp q10, q11, [sp, #416]
    ldp q12, q13, [sp, #448]
    ldp q14, q15, [sp, #480]
    ldp q16, q17, [sp, #512]
    ldp q18, q19, [sp, #544]
    ldp q20, q21, [sp, #576]
    ldp q22, q23, [sp, #608]
    ldp q24, q25, [sp, #640]
    ldp q26, q27, [sp, #672]
    ldp q28, q29, [sp, #704]
    ldp q30, q31, [sp, #736]
    ldp x0, x1, [sp, #0]
    ldp x2, x3, [sp, #16]
    ldp x4, x5, [sp, #32]
    ldp x6, x7, [sp, #48]
    ldp x8, x9, [sp, #64]
    ldp x10, x11, [sp, #80]
    ldp x12, x13, [sp, #96]
    ldp x14, x15, [sp, #112]
    ldp x16, x17, [sp, #128]
    ldp x18, x19, [sp, #144]
    ldp x20, x21, [sp, #160]
    ldp x22, x23, [sp, #176]
    ldp x24, x25, [sp, #192]
    ldp x26, x27, [sp, #208]
    ldp x28, x29, [sp, #224]
    ldr x30, [sp, #240]
    add sp, sp, #800
    ret
.size HyperTweakBadgeColorHook, .-HyperTweakBadgeColorHook
.section .note.GNU-stack,"",%progbits
