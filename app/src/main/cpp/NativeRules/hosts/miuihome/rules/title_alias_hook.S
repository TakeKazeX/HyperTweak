// SPDX-License-Identifier: Apache-2.0
// The three sites read the same controller at fp-24. Replay the displaced
// reads and spills, preserving NZCV even when the callback returns no alias.
// x16 is the inline branch scratch. Dart SP (x15) is never used as native SP.
.text
.p2align 2
.macro TITLE_READ name, index, owner, value, low
.global \name
.hidden \name
.type \name, %function
\name:
    bti c
    ldur \owner, [x29, #-24]
    adrp x16, hypertweak_title_field
    ldr w16, [x16, :lo12:hypertweak_title_field]
    ldr \low, [\owner, x16]
    add \value, \value, x28, lsl #32
    adrp x16, hypertweak_title_active
    add x16, x16, :lo12:hypertweak_title_active
    ldar w16, [x16]
    cbz w16, 1f
    stp x30, xzr, [sp, #-16]!
    bl .Lalias
    cbz x16, 2f
    mov \value, x16
2:
    ldr x30, [sp], #16
1:
.if \index == 0
    ldur x6, [x29, #-48]
.else
    stur \value, [x29, #-56]
.endif
    adrp x16, hypertweak_title_next
    add x16, x16, :lo12:hypertweak_title_next
    ldr x16, [x16, #(\index * 8)]
    br x16
.size \name, .-\name
.endm

TITLE_READ HyperTweakTitleText, 0, x4, x5, w5
TITLE_READ HyperTweakTitleShadow, 1, x1, x0, w0
TITLE_READ HyperTweakTitleWrapper, 2, x0, x1, w1

.Lalias:
    sub sp, sp, #704
    stp x0, x1, [sp]
    stp x2, x3, [sp, #16]
    stp x4, x5, [sp, #32]
    stp x6, x7, [sp, #48]
    stp x8, x9, [sp, #64]
    stp x10, x11, [sp, #80]
    stp x12, x13, [sp, #96]
    stp x14, x15, [sp, #112]
    stp x17, x18, [sp, #128]
    str x30, [sp, #144]
    mrs x9, nzcv
    mrs x10, fpcr
    mrs x11, fpsr
    str x9, [sp, #152]
    stp x10, x11, [sp, #160]
    stp q0, q1, [sp, #192]
    stp q2, q3, [sp, #224]
    stp q4, q5, [sp, #256]
    stp q6, q7, [sp, #288]
    stp q8, q9, [sp, #320]
    stp q10, q11, [sp, #352]
    stp q12, q13, [sp, #384]
    stp q14, q15, [sp, #416]
    stp q16, q17, [sp, #448]
    stp q18, q19, [sp, #480]
    stp q20, q21, [sp, #512]
    stp q22, q23, [sp, #544]
    stp q24, q25, [sp, #576]
    stp q26, q27, [sp, #608]
    stp q28, q29, [sp, #640]
    stp q30, q31, [sp, #672]
    ldur x0, [x29, #-24]
    mov x1, x27
    mov x2, x28
    mov x3, x22
    mov x4, x26
    bl HyperTweakTitleAliasApply
    mov x16, x0
    ldp q0, q1, [sp, #192]
    ldp q2, q3, [sp, #224]
    ldp q4, q5, [sp, #256]
    ldp q6, q7, [sp, #288]
    ldp q8, q9, [sp, #320]
    ldp q10, q11, [sp, #352]
    ldp q12, q13, [sp, #384]
    ldp q14, q15, [sp, #416]
    ldp q16, q17, [sp, #448]
    ldp q18, q19, [sp, #480]
    ldp q20, q21, [sp, #512]
    ldp q22, q23, [sp, #544]
    ldp q24, q25, [sp, #576]
    ldp q26, q27, [sp, #608]
    ldp q28, q29, [sp, #640]
    ldp q30, q31, [sp, #672]
    ldr x9, [sp, #152]
    ldp x10, x11, [sp, #160]
    msr nzcv, x9
    msr fpcr, x10
    msr fpsr, x11
    ldr x30, [sp, #144]
    ldp x17, x18, [sp, #128]
    ldp x14, x15, [sp, #112]
    ldp x12, x13, [sp, #96]
    ldp x10, x11, [sp, #80]
    ldp x8, x9, [sp, #64]
    ldp x6, x7, [sp, #48]
    ldp x4, x5, [sp, #32]
    ldp x2, x3, [sp, #16]
    ldp x0, x1, [sp]
    add sp, sp, #704
    ret
