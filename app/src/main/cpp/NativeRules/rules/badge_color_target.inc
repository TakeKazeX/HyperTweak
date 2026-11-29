// SPDX-License-Identifier: Apache-2.0
// Notification badge colour that follows the app icon.
//
// The launcher draws a desktop badge with MessageDecorationBox. Its build method
// reads the single theme colour from MessageBadgeColorController and, for a
// non-empty message, wraps _buildDecoration in a ValueListenableBuilder whose
// builder closure is matched here. _buildDecoration derives the badge colour with a
// virtual `color.withAlpha(alpha)` and stores the result in MessageDecoration,
// which _MessageBoxPainter later paints. Color.withAlpha always allocates the
// Color it returns, so its tail can rewrite r/g/b of that fresh object without
// touching the shared theme colour.
//
// The hook is the withAlpha tail. It acts only when it returns to the virtual
// call inside _buildDecoration and that frame returns to the builder closure. The
// closure's own stack arguments then give its BuildContext. From that Element the
// owning icon is reached with an exact shape:
//   ValueListenableBuilder element -> MessageDecorationBox element (its widget is
//   the closure's MessageDecorationBox) -> builder element (the class allocated by
//   wrapWithMessage's GetBuilder closure) -> GetBuilder element (the class and
//   update id "shortcut_icon_controller_message_id" allocated by wrapWithMessage)
//   -> GetBuilderState.controller, which must equal the controller captured by the
//   intermediate builder's closure context -> ShortcutInfoModel -> package name.
// Every class ID, field, frame slot and pool slot below is decoded from this
// image; the sample offsets in comments are from 801030308.
namespace {
// WithAlpha: 53 words (sample 0x188cd7c)
constexpr uint32_t kWithAlpha[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd100c1efu, 0xaa0103e0u, 0xf81f83a1u, 0xf81f03a2u,
    0x97ffee17u, 0xf85f83a1u, 0xf81e83a0u, 0x97fffafbu, 0xf85f83a1u, 0xf81e03a0u,
    0x97ffff4eu, 0xf85f03a1u, 0xf81d83a0u, 0xd3407c21u, 0x12001c22u, 0xd3407c42u,
    0x9e620040u, 0xfd6edb61u, 0x1e611802u, 0xfc1d03a2u, 0x9406bb3eu, 0x91403361u,
    0xf947c421u, 0xb8027001u, 0xfc5d03a0u, 0xfc007000u, 0xf85e83a1u, 0xd3407c21u,
    0x12001c22u, 0xd3407c42u, 0x9e620040u, 0xfd6edb61u, 0x1e611802u, 0xfc00f002u,
    0xf85e03a1u, 0xd3407c21u, 0x12001c22u, 0xd3407c42u, 0x9e620040u, 0x1e611802u,
    0xfc017002u, 0xf85d83a1u, 0xd3407c21u, 0x12001c22u, 0xd3407c42u, 0x9e620040u,
    0x1e611802u, 0xfc01f002u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kWithAlphaMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffe00fffu, 0xffe00fffu,
    0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xfc000000u, 0xffe00fffu, 0xffe00fffu,
    0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffe00fffu, 0xfc000000u, 0xffc003ffu,
    0xffc003ffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffe00fffu,
    0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
// BuildDecoration: 142 words (sample 0x1592ca8)
constexpr uint32_t kBuildDecoration[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10141efu, 0xfd6edb60u, 0xaa0103f7u, 0xaa0203f4u,
    0xaa0303f3u, 0xf81e83a1u, 0xf81e03a2u, 0xf81d83a3u, 0xb840b2f8u, 0x8b1c8318u,
    0xf81f03b8u, 0xfc41b2e1u, 0x1e600822u, 0x4ea21c40u, 0xa9bf79fdu, 0xaa0f03fdu,
    0x927cedefu, 0x910001ffu, 0xf943af50u, 0xf9035b50u, 0xd63f0200u, 0xd2800110u,
    0xf9035b50u, 0xf9433f50u, 0xd140061fu, 0xaa1d03efu, 0xa8c179fdu, 0x1e602000u,
    0x54000e06u, 0x9e780000u, 0x935efc10u, 0xeb80fe1fu, 0x54000d81u, 0xd37ff800u,
    0x93417c03u, 0x36000040u, 0xf8407003u, 0xaa0303e2u, 0xf81f83a3u, 0x91406f61u,
    0xf945e021u, 0x940be80au, 0xf81d03a0u, 0xf9403f40u, 0xf967dc00u, 0xf9402370u,
    0x6b10001fu, 0x54000081u, 0x91407762u, 0xf9419442u, 0x941d5c0au, 0xb8407001u,
    0x8b1c8021u, 0x940e0494u, 0xfc443000u, 0xfc1b83a0u, 0x9413db1au, 0xaa0003e3u,
    0x910082c0u, 0xf81c83a3u, 0xb8007060u, 0xf85d03a0u, 0xb800b060u, 0xfc5b83a0u,
    0xa9460740u, 0x91004000u, 0xeb00003fu, 0x54000a89u, 0xf9003340u, 0xd1003c00u,
    0xd29c2b81u, 0xf2a00061u, 0xf81ff001u, 0xfc007000u, 0xb801f060u, 0xf85e03a1u,
    0xf85ff020u, 0xd34c7c00u, 0xf85f83a2u, 0x9102a41eu, 0xf87e7abeu, 0xd63f03c0u,
    0xf85e83a1u, 0xf81e03a0u, 0x94000077u, 0xf85e83a1u, 0xfc1b83a0u, 0x9400005cu,
    0xfc1b03a0u, 0x9412ceb2u, 0xfc5b83a0u, 0xf81d03a0u, 0xfc007000u, 0xfc5b03a1u,
    0xfc00f001u, 0xfc017000u, 0xfc01f001u, 0xf85e83a1u, 0x9400003bu, 0xfc1b83a0u,
    0x9411d888u, 0xfc5b83a0u, 0xf81c03a0u, 0xfc007000u, 0xfc00f000u, 0xf85e83a1u,
    0xfc413020u, 0xfc1b83a0u, 0x941aa629u, 0xaa0003e1u, 0xf85f03a0u, 0xf81e83a1u,
    0xb802b020u, 0xf85d03a0u, 0xb8027020u, 0xf85c03a0u, 0xb8033020u, 0xf85c83a0u,
    0xb802f020u, 0xfc5b83a0u, 0xfc037020u, 0xf85e03a0u, 0xb8007020u, 0x91424f60u,
    0xf9464c00u, 0xb8013020u, 0x91404760u, 0xf9450000u, 0xb8023020u, 0x9418376au,
    0xf85e83a1u, 0xb800f001u, 0x9141ef61u, 0xf940c021u, 0xb8013001u, 0xf85d83a1u,
    0xb800b001u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kBuildDecorationMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu,
    0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffe0001fu,
    0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xff00001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xff00001fu, 0xffffffffu,
    0xffffffffu, 0xfff8001fu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffc003ffu,
    0xffc003ffu, 0xfc000000u, 0xffe00fffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu,
    0xffffffffu, 0xff00001fu, 0xffc003ffu, 0xffc003ffu, 0xfc000000u, 0xffe00fffu,
    0xffffffffu, 0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xfc000000u, 0xffffffffu,
    0xffc003ffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xff00001fu, 0xffc003ffu, 0xffc003ffu,
    0xffe0001fu, 0xffe0001fu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu,
    0xffe00fffu, 0xffe00fffu, 0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xfc000000u,
    0xffe00fffu, 0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xfc000000u, 0xffe00fffu,
    0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xfc000000u, 0xffffffffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffc003ffu,
    0xffc003ffu, 0xffe00fffu, 0xffc003ffu, 0xffc003ffu, 0xffe00fffu, 0xfc000000u,
    0xffe00fffu, 0xffe00fffu, 0xffc003ffu, 0xffc003ffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
// ValueBuilder: 17 words (sample 0x159303c)
constexpr uint32_t kValueBuilder[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xf94017a0u, 0xb8417001u, 0x8b1c8021u, 0xb840f020u,
    0x8b1c8000u, 0xf9400ba3u, 0x6b16007fu, 0x540000e0u, 0xaa0003e1u, 0xf9400fa2u,
    0x97ffff0fu, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u, 0x941d64dbu,
};
constexpr uint32_t kValueBuilderMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu,
    0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xff00001fu, 0xffffffffu, 0xffc003ffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
};
// WrapWithMessage: 39 words (sample 0x1867c88)
constexpr uint32_t kWrapWithMessage[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10061efu, 0xf81f83a1u, 0xf81f03a2u, 0xd2800021u,
    0x94120bcau, 0xaa0003e2u, 0xf85f03a0u, 0xf81e83a2u, 0xb800f040u, 0xf85f83a0u,
    0xb840f003u, 0x8b1c8063u, 0xf81f03a3u, 0xf97f0b61u, 0x940d158cu, 0xaa0003e3u,
    0x910082c0u, 0xf81f83a3u, 0xb8013060u, 0xf85e83a2u, 0x9142d361u, 0xf942ac21u,
    0x94120ca9u, 0xaa0003e1u, 0xf85f83a0u, 0xb800f001u, 0x9100c2c1u, 0xb801f001u,
    0xb8023001u, 0xf85f03a1u, 0xb801b001u, 0x91407761u, 0xf9459021u, 0xb8017001u,
    0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kWrapWithMessageMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffe00fffu, 0xffe00fffu, 0xffe0001fu,
    0xfc000000u, 0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu,
    0xffc003ffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffc003ffu, 0xffc003ffu,
    0xfc000000u, 0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffc003ffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffc003ffu, 0xffc003ffu, 0xffe00fffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu,
};
// OuterClosure: 87 words (sample 0x1867d24)
constexpr uint32_t kOuterClosure[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10081efu, 0xf9400fa0u, 0xb8417001u, 0x8b1c8021u,
    0xf81f83a1u, 0xd2800041u, 0x94120ba1u, 0xaa0003e2u, 0xf85f83a0u, 0xf81f03a2u,
    0xb800b040u, 0xf9400ba3u, 0xb800f043u, 0xb844f061u, 0x8b1c8021u, 0x372001e1u,
    0xb84c7061u, 0x8b1c8021u, 0xb8407024u, 0x34000124u, 0xaa0303e1u, 0x94064f1bu,
    0xf9400ba0u, 0xb845f001u, 0x8b1c8021u, 0xd27c0022u, 0xaa0203e1u, 0x14000005u,
    0xaa0303e0u, 0x14000002u, 0xaa0303e0u, 0x9100c2c1u, 0xf85f03a2u, 0xb8013041u,
    0x36200301u, 0xb84c7001u, 0x8b1c8021u, 0xb8407023u, 0x35000243u, 0xf85f83a1u,
    0xb840f020u, 0x8b1c8000u, 0xf81e83a0u, 0x940f47f6u, 0xaa0003e1u, 0xf9407f60u,
    0xb800b020u, 0xf85e83a0u, 0xb800f020u, 0xf801303fu, 0x1e6e1000u, 0xfc01b020u,
    0xaa0103e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u, 0xf85f83a1u, 0x14000002u,
    0xf85f83a1u, 0xb8453003u, 0x8b1c8063u, 0xf9402370u, 0x6b10007fu, 0x54000260u,
    0xf81e03a3u, 0xb840f020u, 0x8b1c8000u, 0xf81e83a0u, 0x9142d361u, 0xf942b021u,
    0x94120c52u, 0xf81f83a0u, 0x940c817au, 0xf85f83a1u, 0xb800f001u, 0xf85e83a1u,
    0xb8013001u, 0xf85e03a1u, 0xb800b001u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
    0x9140bf69u, 0xf9447d29u, 0x941211fdu,
};
constexpr uint32_t kOuterClosureMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffe00fffu, 0xffffffffu,
    0xffe00fffu, 0xffe0001fu, 0xfc000000u, 0xffffffffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffc003ffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xfff8001fu,
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xff00001fu, 0xffffffffu, 0xfc000000u,
    0xffc003ffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffc003ffu, 0xffe00fffu, 0xffe00fffu,
    0xfff8001fu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xff00001fu, 0xffe00fffu,
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xfc000000u, 0xffffffffu, 0xffc003ffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffe00fffu, 0xfc000000u,
    0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xff00001fu,
    0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffc003ffu, 0xffc003ffu,
    0xfc000000u, 0xffe00fffu, 0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffc003ffu, 0xffc003ffu, 0xfc000000u,
};
// InnerClosure: 83 words (sample 0x1867e80)
constexpr uint32_t kInnerClosure[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10061efu, 0xf94013a0u, 0xb8417001u, 0x8b1c8021u,
    0xb840f020u, 0x8b1c8000u, 0xb84c7002u, 0x8b1c8042u, 0xf81f83a2u, 0xb8413023u,
    0x8b1c8063u, 0x372005e3u, 0xb8453001u, 0x8b1c8021u, 0xf9402370u, 0x6b10003fu,
    0x540007a0u, 0xb841b020u, 0x8b1c8000u, 0xf85ff001u, 0xd34c7c21u, 0xaa0003f0u,
    0xaa0103e0u, 0xaa1003e1u, 0xd13ff81eu, 0xf87e7abeu, 0xd63f03c0u, 0xaa0003e3u,
    0xaa1603e2u, 0xaa1603e1u, 0xf81f03a3u, 0xd2800784u, 0x36000060u, 0xf85ff004u,
    0xd34c7c84u, 0xf100f89fu, 0x540000a0u, 0xf961ab68u, 0x9142d363u, 0xf942b463u,
    0x94121b1au, 0xf85f03a0u, 0xfc407000u, 0x6e211c21u, 0x1e602020u, 0x5400008du,
    0x6e201c00u, 0x1e6e1001u, 0x1400000cu, 0x1e6e1001u, 0x1e612000u, 0x5400006du,
    0x1e6e1000u, 0x14000007u, 0x1e602000u, 0x540000a7u, 0x1e6e1000u, 0x14000003u,
    0x1e6e1001u, 0x6e201c00u, 0xf9400ba1u, 0xf85f83a0u, 0xfc1e83a0u, 0x6b16003fu,
    0x54000200u, 0x940f4789u, 0xf85f83a1u, 0xb800b001u, 0xf9400ba1u, 0xb800f001u,
    0xfc5e83a0u, 0xfc013000u, 0x1e6e1000u, 0xfc01b000u, 0xaa1d03efu, 0xa8c179fdu,
    0xd65f03c0u, 0x9140bf69u, 0xf9447d29u, 0x941211abu, 0x9412111bu,
};
constexpr uint32_t kInnerClosureMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffe00fffu, 0xffffffffu,
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffe00fffu,
    0xffffffffu, 0xfff8001fu, 0xffe00fffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xff00001fu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffe00fffu, 0xffe0001fu, 0xfff8001fu, 0xffe00fffu,
    0xffffffffu, 0xffc003ffu, 0xff00001fu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu,
    0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xff00001fu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xff00001fu,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xff00001fu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu,
    0xff00001fu, 0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xffc003ffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xfc000000u, 0xfc000000u,
};
// GetBuilderBuild: 37 words (sample 0x11e1618)
constexpr uint32_t kGetBuilderBuild[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10081efu, 0xb840b020u, 0x8b1c8000u, 0x6b16001fu,
    0x540003a0u, 0xb8413023u, 0x8b1c8063u, 0xf81f03a3u, 0x6b16007fu, 0x54000320u,
    0xb840f004u, 0x8b1c8084u, 0xf81f83a4u, 0xb8407022u, 0x8b1c8042u, 0xaa0403e0u,
    0xaa1603e1u, 0x9142b368u, 0xf944d508u, 0xf8407109u, 0x9142b363u, 0xf944d863u,
    0xd63f0120u, 0xf85f83b0u, 0xf85f03beu, 0xa90041feu, 0xf85f83a0u, 0xf9412364u,
    0xf841f002u, 0xd63f0040u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u, 0x942c2b51u,
    0x942c2b50u,
};
constexpr uint32_t kGetBuilderBuildMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu,
    0xff00001fu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffffffffu, 0xff00001fu,
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffe00fffu, 0xffc003ffu, 0xffc003ffu,
    0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffc003ffu,
    0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xfc000000u,
};
// UpdateMessageModel: 41 words (sample 0xb769c8)
// CellLayoutGetxController._itemPackageName: `item is ShortcutInfoModel` (a class-id
// range test) guarding a direct ShortcutInfoModel.getPackageName call on that item.
// ItemPackageName: 12 words (sample 0x1a493a4)
constexpr uint32_t kItemPackageName[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10181efu, 0xaa0203e0u, 0xf81b03a2u, 0xf85ff001u,
    0xd34c7c21u, 0xd1228830u, 0xf1002e1fu, 0x540000c8u, 0xaa0003e1u, 0x97bbe43du,
};
constexpr uint32_t kItemPackageNameMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffe00fffu, 0xffe00fffu,
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xff00001fu, 0xffffffffu, 0xfc000000u,
};
constexpr uint32_t kUpdateMessageModel[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10081efu, 0xaa0103e5u, 0xaa0203e4u, 0xaa0303e0u,
    0xf81f83a1u, 0xf81f03a2u, 0xf81e83a3u, 0x97fe62abu, 0xf85f83a0u, 0xd2802af1u,
    0xb8716803u, 0x8b1c8063u, 0xf81e03a3u, 0xf85ff060u, 0xd34c7c00u, 0xd122a010u,
    0xf100061fu, 0x54000248u, 0xaa0303e0u, 0xaa1603e2u, 0xaa1603e1u, 0xf85ff004u,
    0xd34c7c84u, 0xd122a084u, 0xf100049fu, 0x540000c9u, 0x91406b68u, 0xf9459908u,
    0x9140d363u, 0xf9410063u, 0x943a97fau, 0xf85e03a1u, 0xf85f03a2u, 0xf85e83a3u,
    0x94000005u, 0xaa1603e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kUpdateMessageModelMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xfc000000u, 0xffe00fffu, 0xffe0001fu,
    0xffffffffu, 0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffc003ffu,
    0xffc003ffu, 0xff00001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffe00fffu,
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xff00001fu, 0xffc003ffu, 0xffc003ffu,
    0xffc003ffu, 0xffc003ffu, 0xfc000000u, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
// VisitAncestors: 28 words (sample 0x92cd50)
constexpr uint32_t kVisitAncestors[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10081efu, 0xaa0103e0u, 0xaa0203e1u, 0xf81f03a2u,
    0xb8407002u, 0x8b1c8042u, 0xf81f83a2u, 0x6b16005fu, 0x540001c0u, 0xa90005e2u,
    0xaa0103e0u, 0xf9412364u, 0xf841f002u, 0xd63f0040u, 0x910082d0u, 0x6b10001fu,
    0x540000c1u, 0xf85f83a1u, 0xb8407022u, 0x8b1c8042u, 0xf85f03a1u, 0x17fffff1u,
    0xaa1603e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kVisitAncestorsMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffe00fffu,
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffffffffu, 0xff00001fu, 0xffffffffu,
    0xffffffffu, 0xffc003ffu, 0xffe00fffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xff00001fu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
// GetComponentName: 18 words (sample 0x19a5cc0)
constexpr uint32_t kGetComponentName[] = {
    0xd28020f1u, 0xb8716822u, 0x8b1c8042u, 0x36200062u, 0xaa1603e0u, 0xd65f03c0u,
    0xb84bb022u, 0x8b1c8042u, 0xf9402370u, 0x6b10005fu, 0x54000080u, 0xb841f040u,
    0x8b1c8000u, 0xd65f03c0u, 0xa9bf79fdu, 0xaa0f03fdu, 0xf97fb769u, 0x940d1a5bu,
};
constexpr uint32_t kGetComponentNameMask[] = {
    0xffe0001fu, 0xffffffffu, 0xffffffffu, 0xfff8001fu, 0xffffffffu, 0xffffffffu,
    0xffe00fffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xff00001fu, 0xffe00fffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u,
};
// GetPackageName: 28 words (sample 0x9424c4)
constexpr uint32_t kGetPackageName[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10021efu, 0xaa0103e2u, 0xf81f83a1u, 0xf85ff040u,
    0xd34c7c00u, 0xaa0203e1u, 0xd13f5c1eu, 0xf87e7abeu, 0xd63f03c0u, 0x6b16001fu,
    0x54000061u, 0xaa1603e1u, 0x14000003u, 0xb8407001u, 0x8b1c8021u, 0x6b16003fu,
    0x540000c1u, 0xf85f83a2u, 0xb84c3043u, 0x8b1c8063u, 0xaa0303e0u, 0x14000002u,
    0xaa0103e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kGetPackageNameMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffe00fffu, 0xffe00fffu,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xff00001fu, 0xffffffffu, 0xfc000000u, 0xffe00fffu, 0xffffffffu, 0xffffffffu,
    0xff00001fu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
// ElementBuild: 40 words (sample 0x1ca8168)
constexpr uint32_t kElementBuild[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10161efu, 0xaa0103e0u, 0xf81b83a1u, 0xf9403f41u,
    0xf9462021u, 0x37200401u, 0xaa1603e1u, 0xd2800082u, 0x94010eb2u, 0xf81b03a0u,
    0x9141bf70u, 0xf947de10u, 0xb800f010u, 0xf85b83a2u, 0xb8417041u, 0x8b1c8021u,
    0x6b16003fu, 0x540008a0u, 0xf90001e1u, 0x97fec9dbu, 0xf90001e0u, 0x97feeda1u,
    0xf85b03a1u, 0x91004c39u, 0xb9000320u, 0x360000e0u, 0x385ff030u, 0x385ff011u,
    0x8a500a30u, 0xea5c821fu, 0x54000040u, 0x94010746u, 0xf85b03b0u, 0xf90001f0u,
    0x97b0be9bu, 0xaa0003e1u, 0x97b14afcu, 0xf85b83a3u,
};
constexpr uint32_t kElementBuildMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffe00fffu, 0xffc003ffu,
    0xffc003ffu, 0xfff8001fu, 0xffffffffu, 0xffe0001fu, 0xfc000000u, 0xffe00fffu,
    0xffc003ffu, 0xffc003ffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu,
    0xffffffffu, 0xff00001fu, 0xffc003ffu, 0xfc000000u, 0xffc003ffu, 0xfc000000u,
    0xffe00fffu, 0xffc003ffu, 0xffc003ffu, 0xfff8001fu, 0xffe00fffu, 0xffe00fffu,
    0xffffffffu, 0xffffffffu, 0xff00001fu, 0xfc000000u, 0xffe00fffu, 0xffc003ffu,
    0xfc000000u, 0xffffffffu, 0xfc000000u, 0xffe00fffu,
};

template <size_t N>
constexpr BytePattern BdgPattern(const uint32_t (&words)[N], const uint32_t (&masks)[N]) {
    return {reinterpret_cast<const uint8_t*>(words), reinterpret_cast<const uint8_t*>(masks), sizeof(words)};
}
static_assert(sizeof(kWithAlpha) == sizeof(kWithAlphaMask));
static_assert(sizeof(kBuildDecoration) == sizeof(kBuildDecorationMask));
static_assert(sizeof(kValueBuilder) == sizeof(kValueBuilderMask));
static_assert(sizeof(kWrapWithMessage) == sizeof(kWrapWithMessageMask));
static_assert(sizeof(kOuterClosure) == sizeof(kOuterClosureMask));
static_assert(sizeof(kInnerClosure) == sizeof(kInnerClosureMask));
static_assert(sizeof(kGetBuilderBuild) == sizeof(kGetBuilderBuildMask));
static_assert(sizeof(kUpdateMessageModel) == sizeof(kUpdateMessageModelMask));
static_assert(sizeof(kVisitAncestors) == sizeof(kVisitAncestorsMask));
static_assert(sizeof(kGetComponentName) == sizeof(kGetComponentNameMask));
static_assert(sizeof(kGetPackageName) == sizeof(kGetPackageNameMask));
static_assert(sizeof(kItemPackageName) == sizeof(kItemPackageNameMask));
static_assert(sizeof(kElementBuild) == sizeof(kElementBuildMask));

// Instruction indices inside the patterns above.
constexpr size_t kAlphaRed = 6u, kAlphaGreen = 9u, kAlphaBlue = 12u, kAlphaAlloc = 22u, kAlphaA = 27u,
                 kAlphaR = 35u, kAlphaG = 42u, kAlphaB = 49u, kAlphaHook = 49u;
constexpr size_t kDecoMdbSpill = 7u, kDecoColorSpill = 8u, kDecoDirectAlpha = 43u, kDecoColorReload = 77u,
                 kDecoSelector = 81u, kDecoCall = 83u, kDecoResult = 85u;
constexpr size_t kVlbClosure = 2u, kVlbContext = 3u, kVlbBox = 5u, kVlbChild = 7u, kVlbValue = 11u, kVlbCall = 12u;
constexpr size_t kWrapGetBuilder = 16u, kWrapBuilderStore = 27u, kWrapIdAdd = 33u, kWrapIdLdr = 34u, kWrapIdStore = 35u;
constexpr size_t kOuterClosureLoad = 3u, kOuterContext = 4u, kOuterControllerArg = 13u, kOuterControllerStore = 14u,
                 kOuterDirectBox = 45u, kOuterMiddle = 74u, kOuterMiddleBuilder = 76u;
constexpr size_t kInnerClosureLoad = 3u, kInnerContext = 4u, kInnerController = 6u,
                 kInnerBox = 67u;
constexpr size_t kStateWidget = 3u, kStateController = 7u, kStateBuilder = 12u;
constexpr size_t kModelMove = 11u, kModelLoad = 12u;
constexpr size_t kVisitParent = 6u, kVisitParentAgain = 20u;
constexpr size_t kComponentFlagMove = 0u, kComponentFlagLoad = 1u, kComponentFlagTest = 3u,
                 kComponentIntent = 6u, kComponentSentinel = 8u, kComponentField = 11u;
constexpr size_t kPackageComponent = 15u, kPackageField = 20u;
constexpr size_t kElementWidget = 16u, kElementChild = 40u;
constexpr size_t kItemCid = 5u, kItemLow = 7u, kItemSpan = 8u, kItemBranch = 9u, kItemCall = 11u;

constexpr uint32_t kWithAlphaTail[] = {0xfc01f002u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u};
// The shim replays these four words verbatim, so they must match exactly.
constexpr uint32_t kWithAlphaTailMask[] = {0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu};

uint32_t BdgWord(const Image& image, uintptr_t at, size_t index) {
    uint32_t word = 0u;
    return dart::ReadInsn(image, at + index * 4u, &word) ? word : 0u;
}
// Signed imm9 of ldur/stur.
int32_t BdgImm9(uint32_t word) { return static_cast<int32_t>(word << 11u) >> 23; }
uint32_t BdgImm16(uint32_t word) { return (word >> 5u) & 0xffffu; }
uint32_t BdgImm12(uint32_t word) { return (word >> 10u) & 0xfffu; }
uint32_t BdgRt(uint32_t word) { return word & 31u; }
uint32_t BdgRn(uint32_t word) { return (word >> 5u) & 31u; }
// `ldur wT, [xN, #imm]` (32-bit compressed field load) with a positive displacement.
bool BdgFieldLoad(uint32_t word, uint32_t* field) {
    if ((word & 0xffe00c00u) != 0xb8400000u) return false;
    const int32_t imm = BdgImm9(word);
    if (imm <= 0) return false;
    *field = static_cast<uint32_t>(imm);
    return true;
}
// `stur wT, [xN, #imm]` (32-bit compressed field store) with a positive displacement.
bool BdgFieldStore(uint32_t word, uint32_t* field) {
    if ((word & 0xffe00c00u) != 0xb8000000u) return false;
    const int32_t imm = BdgImm9(word);
    if (imm <= 0) return false;
    *field = static_cast<uint32_t>(imm);
    return true;
}
// `stur dT, [xN, #imm]`.
bool BdgDoubleStore(uint32_t word, uint32_t* field) {
    if ((word & 0xffe00c00u) != 0xfc000000u) return false;
    const int32_t imm = BdgImm9(word);
    if (imm <= 0) return false;
    *field = static_cast<uint32_t>(imm);
    return true;
}
// `stur/ldur xT, [x29, #imm]`: a negative frame slot.
bool BdgFrameSlot(uint32_t word, bool store, int32_t* slot) {
    const uint32_t opcode = store ? 0xf8000000u : 0xf8400000u;
    if ((word & 0xffe00c00u) != opcode || BdgRn(word) != 29u) return false;
    *slot = BdgImm9(word);
    return *slot < 0;
}
// `ldr xT, [x29, #imm]`: a positive (caller-pushed argument) slot.
bool BdgArgumentSlot(uint32_t word, uint32_t* slot) {
    if ((word & 0xffc00000u) != 0xf9400000u || BdgRn(word) != 29u) return false;
    *slot = BdgImm12(word) * 8u;
    return *slot >= 0x10u;
}
bool BdgCall(const Image& image, uintptr_t at, size_t index, uintptr_t* target) {
    const uintptr_t pc = at + index * 4u;
    const uint32_t word = BdgWord(image, at, index);
    return dart::IsBl(word) && dart::DecodeBlTarget(pc, word, target) &&
        dart::Contains(image, *target, 12u, dart::kFlagRead | dart::kFlagExec);
}
// Class ID allocated by `bl stub` where stub is `movz x2, #lo; movk x2, #hi, lsl #16; b allocate`.
bool BdgAllocatedCid(const Image& image, uintptr_t at, size_t index, uint32_t* cid, uintptr_t* allocator) {
    uintptr_t stub = 0u;
    uint32_t words[3]{};
    if (!BdgCall(image, at, index, &stub) || !dart::ReadInsns(image, stub, words, 3u) ||
        (words[0] & 0xffe0001fu) != 0xd2800002u || (words[1] & 0xffe0001fu) != 0xf2a00002u ||
        (words[2] & 0xfc000000u) != 0x14000000u) return false;
    const int32_t delta = static_cast<int32_t>(words[2] << 6u) >> 6;
    *allocator = stub + 8u + static_cast<intptr_t>(delta) * 4;
    *cid = ((BdgImm16(words[1]) << 16u) | BdgImm16(words[0])) >> 12u;
    return *cid != 0u;
}
// `movz x17, #imm` followed by `ldr wT, [xN, x17]`: a compressed field beyond the imm9 range.
bool BdgWideFieldLoad(uint32_t move, uint32_t load, uint32_t* field) {
    if ((move & 0xffe0001fu) != 0xd2800011u || (load & 0xfffffc00u) != 0xb8716800u) return false;
    *field = BdgImm16(move);
    return *field != 0u;
}
bool BdgUnique(const Image& image, const BytePattern& pattern, uintptr_t* at) {
    uint32_t count = 0u;
    return dart::FindUniqueBytes(image, pattern, at, &count) && count == 1u;
}

const SiteSpec kBadgeColorSites[] = {
    {"with_alpha", BdgPattern(kWithAlpha, kWithAlphaMask), nullptr, true,
     BdgPattern(kWithAlphaTail, kWithAlphaTailMask), kAlphaHook * 4u},
    {"build_decoration", BdgPattern(kBuildDecoration, kBuildDecorationMask), nullptr, true,
     BdgPattern(kBuildDecoration, kBuildDecorationMask), 0u},
    {"value_builder", BdgPattern(kValueBuilder, kValueBuilderMask), nullptr, true,
     BdgPattern(kValueBuilder, kValueBuilderMask), 0u},
    {"wrap_with_message", BdgPattern(kWrapWithMessage, kWrapWithMessageMask), nullptr, true,
     BdgPattern(kWrapWithMessage, kWrapWithMessageMask), 0u},
    {"message_builder", BdgPattern(kOuterClosure, kOuterClosureMask), nullptr, true,
     BdgPattern(kOuterClosure, kOuterClosureMask), 0u},
    {"message_box_builder", BdgPattern(kInnerClosure, kInnerClosureMask), nullptr, true,
     BdgPattern(kInnerClosure, kInnerClosureMask), 0u},
    {"get_builder_build", BdgPattern(kGetBuilderBuild, kGetBuilderBuildMask), nullptr, true,
     BdgPattern(kGetBuilderBuild, kGetBuilderBuildMask), 0u},
    {"update_message_model", BdgPattern(kUpdateMessageModel, kUpdateMessageModelMask), nullptr, true,
     BdgPattern(kUpdateMessageModel, kUpdateMessageModelMask), 0u},
};

}  // namespace

const TargetSpec kBadgeColorTarget{"badge_color", "libapp.so", kBadgeColorSites,
                                   sizeof(kBadgeColorSites) / sizeof(kBadgeColorSites[0])};

bool DecodeBadgeColorLayout(const Image& image, const uintptr_t* sites, BadgeColorLayout* out) {
    const uintptr_t alpha = sites[0], deco = sites[1], vlb = sites[2], wrap = sites[3], outer = sites[4],
                    inner = sites[5], state = sites[6], update = sites[7];
    BadgeColorLayout layout{};
    // Color.withAlpha: red/green/blue getters, a fresh Color and its four channel stores.
    uintptr_t allocator = 0u, other_allocator = 0u, red = 0u, green = 0u, blue = 0u;
    uint32_t a_field = 0u;
    if (!BdgCall(image, alpha, kAlphaRed, &red) || !BdgCall(image, alpha, kAlphaGreen, &green) ||
        !BdgCall(image, alpha, kAlphaBlue, &blue) || red == green || green == blue || red == blue ||
        !BdgAllocatedCid(image, alpha, kAlphaAlloc, &layout.color_cid, &allocator) ||
        !BdgDoubleStore(BdgWord(image, alpha, kAlphaA), &a_field) ||
        !BdgDoubleStore(BdgWord(image, alpha, kAlphaR), &layout.red_field) ||
        !BdgDoubleStore(BdgWord(image, alpha, kAlphaG), &layout.green_field) ||
        !BdgDoubleStore(BdgWord(image, alpha, kAlphaB), &layout.blue_field) ||
        layout.red_field != a_field + 8u || layout.green_field != a_field + 16u || layout.blue_field != a_field + 24u)
        return false;
    const size_t channels[] = {kAlphaA, kAlphaR, kAlphaG, kAlphaB};
    for (size_t index : channels)
        if (BdgRn(BdgWord(image, alpha, index)) != 0u) return false;
    layout.hook = alpha + kAlphaHook * 4u;

    // _buildDecoration: the receiver box and the input colour spill to frame slots; the
    // virtual withAlpha reads the colour slot and its result replaces it. The direct
    // withAlpha call in the same body proves which function the tail belongs to.
    uintptr_t direct = 0u;
    int32_t reload = 0, result = 0;
    const uint32_t selector_add = BdgWord(image, deco, kDecoSelector);
    if (!BdgFrameSlot(BdgWord(image, deco, kDecoMdbSpill), true, &layout.box_slot) ||
        !BdgFrameSlot(BdgWord(image, deco, kDecoColorSpill), true, &layout.color_slot) ||
        !BdgFrameSlot(BdgWord(image, deco, kDecoColorReload), false, &reload) ||
        !BdgFrameSlot(BdgWord(image, deco, kDecoResult), true, &result) ||
        BdgRt(BdgWord(image, deco, kDecoMdbSpill)) != 1u || BdgRt(BdgWord(image, deco, kDecoColorSpill)) != 2u ||
        reload != layout.color_slot || result != layout.color_slot || layout.box_slot == layout.color_slot ||
        (selector_add & 0xffc0001fu) != 0x9100001eu ||
        BdgWord(image, deco, kDecoCall) != 0xd63f03c0u ||
        !BdgCall(image, deco, kDecoDirectAlpha, &direct) || direct != alpha) return false;
    layout.consume_return = deco + (kDecoCall + 1u) * 4u;

    // ValueListenableBuilder closure: (closure, context, value, child) on the Dart stack;
    // the closure context holds the box, which it passes with value and child.
    uintptr_t vlb_target = 0u;
    uint32_t child = 0u, value = 0u;
    if (!BdgArgumentSlot(BdgWord(image, vlb, kVlbClosure), &layout.closure_slot) ||
        !BdgArgumentSlot(BdgWord(image, vlb, kVlbChild), &child) ||
        !BdgArgumentSlot(BdgWord(image, vlb, kVlbValue), &value) ||
        child != 0x10u || value != child + 8u || layout.closure_slot != value + 16u ||
        !BdgFieldLoad(BdgWord(image, vlb, kVlbContext), &layout.closure_context) ||
        !BdgFieldLoad(BdgWord(image, vlb, kVlbBox), &layout.context_box) ||
        !BdgCall(image, vlb, kVlbCall, &vlb_target) || vlb_target != deco) return false;
    layout.context_slot = value + 8u;
    layout.builder_return = vlb + (kVlbCall + 1u) * 4u;

    // wrapWithMessage: GetBuilder(builder: closure, id: pool string). GetBuilder is
    // generic, so its stub ends in the parameterized allocator, not the plain one.
    PoolRef id{};
    uint32_t builder_store = 0u;
    if (!BdgAllocatedCid(image, wrap, kWrapGetBuilder, &layout.get_builder_cid, &other_allocator) ||
        other_allocator == allocator ||
        !BdgFieldStore(BdgWord(image, wrap, kWrapBuilderStore), &builder_store) ||
        !dart::DecodePoolRef(BdgWord(image, wrap, kWrapIdAdd), BdgWord(image, wrap, kWrapIdLdr), &id) ||
        id.base_reg != 27u || !BdgFieldStore(BdgWord(image, wrap, kWrapIdStore), &layout.get_builder_id) ||
        BdgRt(BdgWord(image, wrap, kWrapIdStore)) != id.dest_reg) return false;
    layout.id_pool = id.add_bytes + id.ldr_offset;

    // GetBuilder builder closure: (closure, controller). It keeps the controller in a new
    // context and returns the middle builder, whose own builder returns the box.
    uint32_t outer_closure = 0u, outer_controller = 0u, outer_store = 0u, outer_context = 0u,
             middle_builder = 0u;
    if (!BdgArgumentSlot(BdgWord(image, outer, kOuterClosureLoad), &outer_closure) ||
        !BdgArgumentSlot(BdgWord(image, outer, kOuterControllerArg), &outer_controller) ||
        outer_controller != 0x10u || outer_closure != 0x18u ||
        !BdgFieldLoad(BdgWord(image, outer, kOuterContext), &outer_context) ||
        outer_context != layout.closure_context ||
        !BdgFieldStore(BdgWord(image, outer, kOuterControllerStore), &outer_store) ||
        !BdgAllocatedCid(image, outer, kOuterDirectBox, &layout.box_cid, &other_allocator) ||
        other_allocator != allocator ||
        !BdgAllocatedCid(image, outer, kOuterMiddle, &layout.middle_cid, &other_allocator) ||
        other_allocator != allocator ||
        !BdgFieldStore(BdgWord(image, outer, kOuterMiddleBuilder), &middle_builder)) return false;
    layout.middle_builder = middle_builder;
    layout.controller_context = outer_store;

    // Middle builder closure: reads the controller back from that context and builds the box.
    uint32_t inner_closure = 0u, inner_context = 0u, inner_controller = 0u, inner_box_cid = 0u;
    if (!BdgArgumentSlot(BdgWord(image, inner, kInnerClosureLoad), &inner_closure) ||
        !BdgFieldLoad(BdgWord(image, inner, kInnerContext), &inner_context) ||
        inner_context != layout.closure_context ||
        !BdgFieldLoad(BdgWord(image, inner, kInnerController), &inner_controller) ||
        inner_controller != layout.controller_context ||
        !BdgAllocatedCid(image, inner, kInnerBox, &inner_box_cid, &other_allocator) ||
        other_allocator != allocator || inner_box_cid != layout.box_cid) return false;

    // GetBuilderState.build passes `controller` to `widget.builder`, the field that
    // wrapWithMessage stores the builder closure into.
    uint32_t state_builder = 0u;
    if (!BdgFieldLoad(BdgWord(image, state, kStateWidget), &layout.state_widget) ||
        !BdgFieldLoad(BdgWord(image, state, kStateController), &layout.state_controller) ||
        !BdgFieldLoad(BdgWord(image, state, kStateBuilder), &state_builder) ||
        state_builder != builder_store || layout.state_widget == layout.state_controller) return false;

    // updateMessageModel: the controller's shortCutInfoModel field. Its own class test
    // only selects AppInfoModel; the ShortcutInfoModel range comes from _itemPackageName.
    if (!BdgWideFieldLoad(BdgWord(image, update, kModelMove), BdgWord(image, update, kModelLoad),
                          &layout.controller_model)) return false;
    *out = layout;
    return true;
}

bool DecodeBadgeColorModel(const Image& image, BadgeColorLayout* out) {
    BadgeColorLayout layout = *out;
    uintptr_t visit = 0u, component = 0u, package = 0u;
    if (!BdgUnique(image, BdgPattern(kVisitAncestors, kVisitAncestorsMask), &visit) ||
        !BdgUnique(image, BdgPattern(kGetComponentName, kGetComponentNameMask), &component) ||
        !BdgUnique(image, BdgPattern(kGetPackageName, kGetPackageNameMask), &package)) return false;
    // `item is ShortcutInfoModel` -> item.getPackageName(): the range is the class set
    // getPackageName serves, proven by the guarded direct call landing on it.
    uintptr_t item = 0u, called = 0u;
    if (!BdgUnique(image, BdgPattern(kItemPackageName, kItemPackageNameMask), &item)) return false;
    const uint32_t cid = BdgWord(image, item, kItemCid), low = BdgWord(image, item, kItemLow),
                   span = BdgWord(image, item, kItemSpan), branch = BdgWord(image, item, kItemBranch);
    if ((low & 0xffc0001fu) != 0xd1000010u || BdgRn(low) != BdgRt(cid) || (span & 0xffc003ffu) != 0xf100021fu ||
        (branch & 0xff00001fu) != 0x54000008u || !BdgCall(image, item, kItemCall, &called) || called != package)
        return false;
    layout.app_cid_low = BdgImm12(low) << (((low >> 22u) & 1u) ? 12u : 0u);
    layout.app_cid_span = BdgImm12(span);
    if (layout.app_cid_low == 0u || layout.app_cid_span == 0u || layout.app_cid_span > 64u) return false;
    uint32_t again = 0u;
    if (!BdgFieldLoad(BdgWord(image, visit, kVisitParent), &layout.parent_field) ||
        !BdgFieldLoad(BdgWord(image, visit, kVisitParentAgain), &again) || again != layout.parent_field)
        return false;
    // ShortcutInfoModel.getComponentName: a Bool guard, the intent, its component.
    const uint32_t test = BdgWord(image, component, kComponentFlagTest);
    if (!BdgWideFieldLoad(BdgWord(image, component, kComponentFlagMove),
                          BdgWord(image, component, kComponentFlagLoad), &layout.component_flag) ||
        (test & 0xfff8001fu) != 0x36200002u ||
        !BdgFieldLoad(BdgWord(image, component, kComponentIntent), &layout.model_intent) ||
        (BdgWord(image, component, kComponentSentinel) & 0xffc003e0u) != 0xf9400360u ||
        !BdgFieldLoad(BdgWord(image, component, kComponentField), &layout.intent_component)) return false;
    // The intent is late: compared against the pool's sentinel before use.
    layout.sentinel_pool = BdgImm12(BdgWord(image, component, kComponentSentinel)) * 8u;
    // getPackageName: component.package, else the model's own package field.
    if (!BdgFieldLoad(BdgWord(image, package, kPackageComponent), &layout.component_package) ||
        !BdgFieldLoad(BdgWord(image, package, kPackageField), &layout.model_package)) return false;
    // StatelessElement.build / StatefulElement.build share one shape: both read `widget`
    // for the timeline, then the first rebuilds from `widget`, the second from `state`.
    uintptr_t builds[3]{};
    size_t count = 0u;
    uint32_t total = 0u;
    if (!dart::CollectBytes(image, BdgPattern(kElementBuild, kElementBuildMask), builds, 3u, &count, &total) ||
        count != 2u || total != 2u) return false;
    uint32_t widget[2]{}, child[2]{};
    for (size_t index = 0u; index < 2u; ++index) {
        const uint32_t next = BdgWord(image, builds[index], kElementChild);
        if (!BdgFieldLoad(BdgWord(image, builds[index], kElementWidget), &widget[index]) ||
            !BdgFieldLoad(next, &child[index]) || BdgRn(next) != 3u) return false;
    }
    if (widget[0] != widget[1]) return false;
    const bool first_stateless = child[0] == widget[0];
    if (first_stateless == (child[1] == widget[1])) return false;
    layout.widget_field = widget[0];
    layout.state_field = first_stateless ? child[1] : child[0];
    *out = layout;
    return true;
}
