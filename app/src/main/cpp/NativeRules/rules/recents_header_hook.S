// SPDX-License-Identifier: Apache-2.0
// Replaces the tail `stur w1, [x0, #0xb]; mov x15, x29; ldp x29, x30, [x15], #0x10; ret`
// shared by the recents card header (_buildIconLayout, single task) and the hero
// flight header (_SingleTaskHeaderLayout.build). x0 is the freshly built outer
// Row(start, min)[Flexible(Row[icon, SizedBox gap, title]), lock...], x1 its children
// list, and x29 still the builder's frame. Each site has its own entry, which only
// selects that builder's frame slots (gap, icon size).
//
// The stock store runs first. With a request bit set and the decoded contract
// ready, the shim then edits the new widgets in place:
//   bit 1  inner children [icon, gap] -> the host's empty widget;
//   bit 2  inner children [gap, title] -> the host's empty widget;
//   bit 0  outer Row mainAxisAlignment: start -> center. With the icon and title
//          both shown, the title itself is centred: the inner Row becomes
//          [icon, title, gap box] with Flex.spacing = gap and the gap box as wide as
//          the icon, so the title sits mid-way. The values come from the builder's
//          own frame, and the gap slot must equal the gap box's Double; otherwise
//          only the whole group is centred.
// The empty widget is reused for two siblings only while its key is null.
// Every object on the path is class-checked, and a pointer store whose write
// barrier would be needed is skipped, so any surprise leaves the stock Row. The
// frame is then popped exactly as the stock tail does. Clobbers x1-x7, x16, x17
// and NZCV, which a Dart return leaves undefined. The counters and the cached
// center slot are owned by the Dart UI thread that runs this code.
.text
.p2align 2
.macro LOADX reg, symbol
    adrp \reg, \symbol
    add \reg, \reg, :lo12:\symbol
    ldar \reg, [\reg]
.endm
.macro LOADW reg, xreg, symbol
    adrp \xreg, \symbol
    add \xreg, \xreg, :lo12:\symbol
    ldar \reg, [\xreg]
.endm
.macro COUNT symbol
    adrp x16, \symbol
    add x16, x16, :lo12:\symbol
    ldr x17, [x16]
    add x17, x17, #1
    str x17, [x16]
.endm
// \reg = decompressed field, or branch to \fail for a Smi or null.
.macro OBJECT reg, base, offset, fail
    ldur w\reg, [\base, #\offset]
    add x\reg, x\reg, x28, lsl #32
    tbz w\reg, #0, \fail
    cmp w\reg, w22
    b.eq \fail
.endm
// Branches to \fail unless the class ID of \obj equals the value of \symbol.
.macro CLASS obj, symbol, fail
    ldur x16, [\obj, #-1]
    ubfx x16, x16, #12, #20
    LOADX x17, \symbol
    cmp x16, x17
    b.ne \fail
.endm
// Branches to \fail when storing \value into \target would need a write barrier.
.macro NOBARRIER target, value, fail
    ldurb w16, [\target, #-1]
    ldurb w17, [\value, #-1]
    and x16, x17, x16, lsr #2
    tst x16, x28, lsr #32
    b.ne \fail
.endm

.global HyperTweakRecentsHeaderCardHook
.hidden HyperTweakRecentsHeaderCardHook
.type HyperTweakRecentsHeaderCardHook, %function
HyperTweakRecentsHeaderCardHook:
    bti c
    stur w1, [x0, #0xb]
    adrp x6, hypertweak_recents_header_card_slots
    add x6, x6, :lo12:hypertweak_recents_header_card_slots
    b 0f
.size HyperTweakRecentsHeaderCardHook, .-HyperTweakRecentsHeaderCardHook

.global HyperTweakRecentsHeaderFlightHook
.hidden HyperTweakRecentsHeaderFlightHook
.type HyperTweakRecentsHeaderFlightHook, %function
HyperTweakRecentsHeaderFlightHook:
    bti c
    stur w1, [x0, #0xb]
    adrp x6, hypertweak_recents_header_flight_slots
    add x6, x6, :lo12:hypertweak_recents_header_flight_slots
0:
    LOADW w7, x16, hypertweak_recents_header_requested
    cbz w7, 9f
    LOADW w16, x16, hypertweak_recents_header_ready
    cbz w16, 9f
    COUNT hypertweak_recents_header_hits
    CLASS x0, hypertweak_recents_header_row_cid, 9f
    // outer.children[0] must be Flexible(child: inner Row) with three children:
    // x3 = inner array, x5 = inner Row.
    ldur w2, [x1, #0xb]
    tbnz w2, #0, 5f
    cmp w2, #2
    b.lo 5f
    OBJECT 3, x1, 0xf, 5f
    OBJECT 4, x3, 0xf, 5f
    CLASS x4, hypertweak_recents_header_flexible_cid, 5f
    LOADX x17, hypertweak_recents_header_flexible_child_field
    ldr w5, [x4, x17]
    add x5, x5, x28, lsl #32
    tbz w5, #0, 5f
    cmp w5, w22
    b.eq 5f
    CLASS x5, hypertweak_recents_header_row_cid, 5f
    OBJECT 2, x5, 0xb, 5f
    ldur w3, [x2, #0xb]
    cmp w3, #6
    b.ne 5f
    OBJECT 3, x2, 0xf, 5f
    ldur w4, [x3, #0xb]
    tbnz w4, #0, 5f
    cmp w4, #6
    b.lo 5f
    tst w7, #6
    b.eq 3f
    // Hide: the empty widget into the icon/gap or gap/title slots.
    LOADX x17, hypertweak_recents_header_empty_pool
    ldr x4, [x27, x17]
    tbz w4, #0, 5f
    cmp w4, w22
    b.eq 5f
    ldur w16, [x4, #7]
    cmp w16, w22
    b.ne 5f
    NOBARRIER x3, x4, 5f
    tbz w7, #1, 1f
    stur w4, [x3, #0xf]
    stur w4, [x3, #0x13]
1:
    tbz w7, #2, 2f
    stur w4, [x3, #0x13]
    stur w4, [x3, #0x17]
2:
    COUNT hypertweak_recents_header_hidden
    b 5f
3:
    tbz w7, #0, 9f
    // Title centring. x2 = gap SizedBox, x4 = its width Double, x1 = gap bits.
    OBJECT 2, x3, 0x13, 5f
    CLASS x2, hypertweak_recents_header_sizedbox_cid, 5f
    LOADX x17, hypertweak_recents_header_sizedbox_width_field
    ldr w4, [x2, x17]
    add x4, x4, x28, lsl #32
    tbz w4, #0, 5f
    cmp w4, w22
    b.eq 5f
    CLASS x4, hypertweak_recents_header_double_cid, 5f
    ldur x1, [x4, #7]
    ldr x17, [x6]
    ldr x17, [x29, x17]
    cmp x17, x1
    b.ne 5f
    // x6 = icon size bits: a positive double below 256.
    ldr x17, [x6, #8]
    ldr x6, [x29, x17]
    cmp x6, #0
    b.le 5f
    movz x17, #0x4070, lsl #48
    cmp x6, x17
    b.hs 5f
    // The title moves to slot 1 and the gap box to slot 2.
    NOBARRIER x3, x2, 5f
    OBJECT 2, x3, 0x17, 5f
    NOBARRIER x3, x2, 5f
    ldur w16, [x3, #0x13]
    ldur w17, [x3, #0x17]
    stur w17, [x3, #0x13]
    stur w16, [x3, #0x17]
    stur x6, [x4, #7]
    LOADX x17, hypertweak_recents_header_spacing_field
    str x1, [x5, x17]
    COUNT hypertweak_recents_header_title_centered
5:
    tbz w7, #0, 9f
    // The current alignment must be the decoded `start`. `_Enum.index` is an
    // unboxed int64 at +7 (the decoder proves the image unboxes it).
    LOADX x17, hypertweak_recents_header_main_field
    ldr w2, [x0, x17]
    LOADX x17, hypertweak_recents_header_start_pool
    ldr x3, [x27, x17]
    cmp w2, w3
    b.ne 9f
    tbz w3, #0, 9f
    ldur x16, [x3, #7]
    cbnz x16, 9f
    ldur x6, [x3, #-1]
    ubfx x6, x6, #12, #20
    LOADX x4, hypertweak_recents_header_center_slot
    cbnz x4, 7f
    // First use in this image: the candidate of start's class with raw index 2.
    adrp x5, hypertweak_recents_header_center_pools
    add x5, x5, :lo12:hypertweak_recents_header_center_pools
    LOADX x2, hypertweak_recents_header_center_count
6:
    cbz x2, 9f
    ldr x4, [x5], #8
    sub x2, x2, #1
    ldr x3, [x27, x4]
    tbz w3, #0, 6b
    cmp w3, w22
    b.eq 6b
    ldur x16, [x3, #-1]
    ubfx x16, x16, #12, #20
    cmp x16, x6
    b.ne 6b
    ldur x16, [x3, #7]
    cmp x16, #2
    b.ne 6b
    adrp x16, hypertweak_recents_header_center_slot
    add x16, x16, :lo12:hypertweak_recents_header_center_slot
    stlr x4, [x16]
7:
    ldr x3, [x27, x4]
    tbz w3, #0, 9f
    ldur x16, [x3, #-1]
    ubfx x16, x16, #12, #20
    cmp x16, x6
    b.ne 9f
    NOBARRIER x0, x3, 9f
    LOADX x17, hypertweak_recents_header_main_field
    str w3, [x0, x17]
    COUNT hypertweak_recents_header_centered
9:
    mov x15, x29
    ldp x29, x30, [x15], #0x10
    ret
.size HyperTweakRecentsHeaderFlightHook, .-HyperTweakRecentsHeaderFlightHook
.section .note.GNU-stack,"",%progbits
