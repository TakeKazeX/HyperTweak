// SPDX-License-Identifier: Apache-2.0
// Instruction/data-flow contracts. Runtime locations, allocation CIDs and strategy fields
// are decoded from the current image; there is no version/build-ID/address table.
// Discovery uses bounded semantic bodies and cross-call/field relationships.
// Short entry seeds enumerate candidates; they do not establish target identity.
// The constructor's two local argument spills may exchange slots; their pairing
// is validated below instead of treating the compiler's spill order as an ABI.
namespace {
constexpr uint32_t kStackGetterWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10081efu, 0xaa0103e3u,
    0xf81f03a1u, 0xf81e83a2u, 0x937f7840u, 0xeb80045fu,
};
constexpr uint32_t kStackGetterMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
constexpr uint32_t kStackProducerWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10161efu, 0xaa0103e0u,
    0xf81f83a1u, 0x94000000u, 0xd2800003u, 0xf85f83a2u,
};
constexpr uint32_t kStackProducerMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu,
};
constexpr uint32_t kStackFactoryWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10081efu, 0xf81e83a2u,
    0xb8413080u, 0xb841f083u, 0x8b1c8063u, 0x91400370u,
};
constexpr uint32_t kStackBuilderWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10241efu, 0xf9400fa0u,
    0xb8417001u, 0x8b1c8021u, 0xf81f83a1u, 0xd2800021u,
};
constexpr uint32_t kStackBuilderMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
constexpr uint32_t kStackChildrenWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10101efu, 0xf9400ba0u,
    0xb8417001u, 0x8b1c8021u, 0xf81f83a1u, 0xd2800021u,
};
// The closure-context size (mov x1, #slots) grows with captured variables.
constexpr uint32_t kStackChildrenMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffe0001fu,
};
constexpr uint8_t kStackCountWindow[] = {0xe3,0x03,0x00,0xaa,0xa0,0x83,0x5f,0xf8,0xa3,0x03,0x1f,0xf8,0x02,0x7c,0x41,0x93};
constexpr uint8_t kStackLoopWindow[] = {0x80,0xf8,0x7f,0xd3,0xb0,0x03,0x5f,0xf8,0xe0,0x41,0x00,0xa9,0xa0,0x03,0x5f,0xf8};
constexpr uint8_t kStackReturn[] = {0x00,0x80,0x1c,0x8b,0xef,0x03,0x1d,0xaa,0xfd,0x79,0xc1,0xa8,0xc0,0x03,0x5f,0xd6};
constexpr uint32_t kStackFrameWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xb846b020u, 0x8b1c8000u, 0x372000e0u, 0x910082c0u,
    0xb807f020u, 0xaa1603e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u, 0x94000000u,
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
};
constexpr uint32_t kStackFrameMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
};
constexpr uint32_t kStackRefreshWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd102a1efu, 0xf9400340u, 0xf9400000u, 0xf9400370u,
    0x6b10001fu, 0x54000061u, 0xf9400362u, 0x94000000u, 0xaa0003e1u, 0x94000000u,
    0xaa0003e2u, 0xf81983a2u, 0xb840b041u, 0x8b1c8021u, 0xf85ff020u, 0xd34c7c00u,
    0xd28e7e11u, 0xf2a00051u, 0x8b11001eu, 0xf87e7abeu, 0xd63f03c0u, 0xf85ff001u,
    0xd34c7c21u, 0xaa0003f0u, 0xaa0103e0u, 0xaa1003e1u, 0xd2902e11u, 0xf2a00031u,
    0x8b11001eu, 0xf87e7abeu, 0xd63f03c0u, 0xaa0003e2u, 0xf81983a2u, 0xf85ff040u,
    0xd34c7c00u, 0xaa0203e1u, 0x9118f81eu, 0xf87e7abeu, 0xd63f03c0u, 0x37200e60u,
    0xf85983a2u, 0xf85ff040u, 0xd34c7c00u, 0xaa0203e1u, 0x9128501eu, 0xf87e7abeu,
    0xd63f03c0u, 0xaa0003e1u, 0xf81903a1u, 0xb840b020u, 0x8b1c8000u, 0xd2800782u,
    0x36000060u, 0xf85ff002u, 0xd34c7c42u, 0xf90001e0u, 0xaa0203e0u, 0xf9400364u,
    0xd28c2ab1u, 0x8b11001eu, 0xf87e7abeu, 0xd63f03c0u, 0xf81883a0u, 0xf9400340u,
    0xf9400000u, 0xf9400370u, 0x6b10001fu, 0x54000061u, 0xf9400362u, 0x94000000u,
    0xf81803a0u, 0xf9400370u, 0xf85883beu, 0xa90041feu, 0xf9400364u, 0x94000000u,
    0x37200980u, 0xf85883a1u, 0x94000000u, 0xaa1603e1u, 0xd2800042u, 0xf81903a0u,
    0x94000000u, 0xf81803a0u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    0x94000000u, 0xaa0003e2u, 0xf85803a0u, 0xf81783a2u, 0xb800f040u, 0xd2800040u,
    0xb800b040u, 0xf9400361u, 0x94000000u, 0xaa0003e4u, 0xf85783a3u, 0xf81703a4u,
    0xb800b083u, 0xd2800025u, 0xf800f085u, 0xf801709fu, 0xb840b060u, 0x93417c01u,
    0xf100043fu, 0x54000be1u, 0xf8417082u, 0xeb01005fu, 0x5400050au, 0xaa0103e0u,
    0xaa0203e1u, 0xeb00003fu, 0x54000c42u, 0xb840f060u, 0x8b1c8000u, 0x8b020810u,
    0xb840f206u, 0x8b1c80c6u, 0xaa0603e0u, 0xf81803a6u, 0xb801f080u, 0x360000e0u,
    0x385ff090u, 0x385ff011u, 0x8a500a30u, 0xea5c821fu, 0x54000040u, 0x94000000u,
    0x91000440u, 0xf8017080u, 0x6b1600dfu, 0x54000141u, 0xaa0603e0u, 0xaa1603e2u,
    0xaa1603e1u, 0x6b16001fu, 0x540000a1u, 0xf9400368u, 0x91400363u, 0xf9400063u,
    0x94000000u, 0xf85903a1u, 0xf85803a2u, 0x94000000u, 0xf85783a3u, 0xf85703a4u,
    0xd2800025u, 0x17ffffd3u, 0xaa0403e0u, 0xb801f016u, 0xf85983a2u, 0x17ffff88u,
    0xf9400340u, 0xf9400000u, 0xf9400370u, 0x6b10001fu, 0x54000061u, 0xf9400362u,
    0x94000000u, 0x91400361u, 0xf9400021u, 0xaa1603e2u, 0xf81803a0u, 0x94000000u,
    0xf85803a1u, 0xaa0003e2u, 0xf9400364u, 0x94000000u, 0x1400001cu, 0xd102a3afu,
    0xf81803a0u, 0xf9400340u, 0xf9400000u, 0xf9400370u, 0x6b10001fu, 0x54000061u,
    0xf9400362u, 0x94000000u, 0xaa1603e1u, 0xd28000c2u, 0xf81683a0u, 0x94000000u,
    0x91400370u, 0xf9400210u, 0xb800f010u, 0x91400370u, 0xf9400210u, 0xb8013010u,
    0xf85803a1u, 0xb8017001u, 0xf90001e0u, 0x94000000u, 0xf85683a1u, 0xaa0003e2u,
    0xf9400364u, 0x94000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    0xaa0303e1u, 0xaa0403e0u, 0x94000000u, 0xaa0003e2u, 0xf85783a1u, 0xf81803a2u,
    0xb800b041u, 0xaa0203e0u, 0x94000000u, 0xd4200000u, 0x94000000u,
};
constexpr uint32_t kStackRefreshMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffe0001fu, 0xffe0001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffe0001fu, 0xffe0001fu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xffe0001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u,
    0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xfc000000u, 0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu,
    0xffc003ffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu,
    0xffc003ffu, 0xfc000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xfc000000u,
};
constexpr uint32_t kStackBeginWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10201efu, 0xaa0203e0u, 0xf81a83a1u, 0xf81a03a2u,
    0xd2800021u, 0x94000000u, 0xaa0003e3u, 0xf85a83a0u, 0xf81983a3u, 0xb800f060u,
    0xb8433001u, 0x8b1c8021u, 0x37200301u, 0xaa1603e1u, 0xd28000c2u, 0x94000000u,
    0xf81903a0u, 0xf9400370u, 0xb800f010u, 0xf9400340u, 0xf9400000u, 0xf9400370u,
    0x6b10001fu, 0x54000061u, 0xf9400362u, 0x94000000u, 0xb8423001u, 0x8b1c8021u,
    0xf85903a0u, 0xb8013001u, 0xf9400370u, 0xb8017010u, 0xf90001e0u, 0x94000000u,
    0xaa0003e1u, 0x94000000u, 0xf85a83a3u, 0xb846f060u, 0x8b1c8000u, 0x6b16001fu,
    0x54000121u, 0xf85a03a0u, 0xb806f060u, 0x385ff070u, 0x385ff011u, 0x8a500a30u,
    0xea5c821fu, 0x54000040u, 0x94000000u, 0xf85a03a0u, 0x6b16001fu, 0x540000a1u,
    0xb8477061u, 0x8b1c8021u, 0xaa0103e2u, 0x14000002u, 0xaa0003e2u, 0xaa0303e1u,
    0x94000000u, 0xf85a83a2u, 0xb807b040u, 0x385ff050u, 0x385ff011u, 0x8a500a30u,
    0xea5c821fu, 0x54000040u, 0x94000000u, 0xf85a03a0u, 0x6b16001fu, 0x54000100u,
    0xb8077040u, 0x385ff050u, 0x385ff011u, 0x8a500a30u, 0xea5c821fu, 0x54000040u,
    0x94000000u, 0x9100c2c0u, 0xb805f040u, 0xf9400360u, 0xb8063040u, 0xd2800001u,
    0x94000000u, 0xf85a83a0u, 0xb844b001u, 0x8b1c8021u, 0xf81a03a1u, 0xf9400370u,
    0xf940035eu, 0xa90041feu, 0x94000000u, 0xf85a83a3u, 0xb804b060u, 0x385ff070u,
    0x385ff011u, 0x8a500a30u, 0xea5c821fu, 0x54000040u, 0x94000000u, 0xf85983a2u,
    0xf9400361u, 0x94000000u, 0xf85a03a1u, 0xaa0003e2u, 0x94000000u, 0xf85a83a0u,
    0xb844f001u, 0x8b1c8021u, 0x94000000u, 0xf85a83a0u, 0x94000000u, 0xf85a83a2u,
    0xf9400363u, 0xb8063043u, 0xaa1603e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
    0xd10203afu, 0xf85a83a2u, 0xf9400363u, 0xf81a03a0u, 0xf81983a1u, 0x94000000u,
    0xf85a83a0u, 0xf9400361u, 0xb8063001u, 0xf85a03a0u, 0xf85983a1u, 0x94000000u,
    0xd4200000u,
};
constexpr uint32_t kStackBeginMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xffc003ffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu,
    0xffc003ffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xfc000000u, 0xffffffffu,
    0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu,
};
constexpr uint32_t kStackLayoutOwnerWords[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10081efu, 0xf81f83a1u,
    0xf81f03a2u, 0xd28000a1u, 0x94000000u, 0xaa0003e2u,
};
constexpr uint32_t kStackLayoutOwnerMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu,
};
// The dispatch table index may fit an ADD immediate instead of MOVZ/MOVK/ADD.
constexpr size_t kDispatchIndex = 18;
const BytePattern kRefreshSeed{reinterpret_cast<const uint8_t*>(kStackRefreshWords),
    reinterpret_cast<const uint8_t*>(kStackRefreshMasks), kDispatchIndex * 4u};
size_t RefreshSpan(const Image& image, uintptr_t at) {
    if (!MatchBytes(image,at,kRefreshSeed,kFlagRead|kFlagExec)) return 0;
    const bool compact = (InsnAt(image,at+kDispatchIndex*4u)&0xffc003ffu)==0x9100001eu;
    const size_t tail = compact ? 21u : kDispatchIndex;
    const BytePattern suffix{reinterpret_cast<const uint8_t*>(kStackRefreshWords+tail),
        reinterpret_cast<const uint8_t*>(kStackRefreshMasks+tail),sizeof(kStackRefreshWords)-tail*4u};
    const size_t start = (kDispatchIndex + (compact ? 1u : 0u))*4u;
    return MatchBytes(image,at+start,suffix,kFlagRead|kFlagExec) ? start+suffix.size : 0;
}
bool FindStackRefresh(const Image& image,uintptr_t* out,uint32_t* count) {
    uintptr_t offsets[64]{};
    size_t stored=0;
    uint32_t total=0;
    *count=0;
    if(!CollectBytes(image,kRefreshSeed,offsets,64,&stored,&total) || total!=stored)return false;
    for(size_t i=0;i<stored;++i) if(RefreshSpan(image,offsets[i])) { *out=offsets[i]; ++*count; }
    return *count==1;
}
bool FindStackGetter(const Image&,uintptr_t*,uint32_t*);
bool FindStackProducer(const Image&,uintptr_t*,uint32_t*);
bool FindStackBuilder(const Image&,uintptr_t*,uint32_t*);
bool FindStackChildren(const Image&,uintptr_t*,uint32_t*);
bool FindStackOwner(const Image&,uintptr_t*,uint32_t*);
bool FindStackFactory(const Image&,uintptr_t*,uint32_t*);
// Entry of the layout factory: frame, saved positional argument and the first
// optional-named-argument descriptor reads. Only compiler operands are masked.
constexpr uint32_t kStackFactoryEntryMasks[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffc003ffu,
};
bool ValidateStackSite(const Image&,unsigned,uintptr_t);
const SiteSpec kFolderStackSites[] = {
    {"getter", {}, FindStackGetter, true, {reinterpret_cast<const uint8_t*>(kStackGetterWords), reinterpret_cast<const uint8_t*>(kStackGetterMasks), 32u}, 0u},
    {"producer", {}, FindStackProducer, true, {reinterpret_cast<const uint8_t*>(kStackProducerWords), reinterpret_cast<const uint8_t*>(kStackProducerMasks), 32u}, 0u},
    {"factory", {}, FindStackFactory, true, {reinterpret_cast<const uint8_t*>(kStackFactoryWords), reinterpret_cast<const uint8_t*>(kStackFactoryEntryMasks), sizeof(kStackFactoryEntryMasks)}, 0u},
    {"builder", {}, FindStackBuilder, true, {reinterpret_cast<const uint8_t*>(kStackBuilderWords), reinterpret_cast<const uint8_t*>(kStackBuilderMasks), 32u}, 0u},
    {"children", {}, FindStackChildren, true, {reinterpret_cast<const uint8_t*>(kStackChildrenWords), reinterpret_cast<const uint8_t*>(kStackChildrenMasks), 32u}, 0u},
    {"frame", {reinterpret_cast<const uint8_t*>(kStackFrameWords), reinterpret_cast<const uint8_t*>(kStackFrameMasks), sizeof(kStackFrameWords)}, nullptr, true, {reinterpret_cast<const uint8_t*>(kStackFrameWords), reinterpret_cast<const uint8_t*>(kStackFrameMasks), 16u}, 0u},
    {"refresh", {}, FindStackRefresh, true, {reinterpret_cast<const uint8_t*>(kStackRefreshWords), reinterpret_cast<const uint8_t*>(kStackRefreshMasks), 16u}, 0u},
    {"layout_owner", {}, FindStackOwner, true, {reinterpret_cast<const uint8_t*>(kStackLayoutOwnerWords), reinterpret_cast<const uint8_t*>(kStackLayoutOwnerMasks), 12u}, 0u},
};
} // namespace
const TargetSpec kFolderStackTarget = {"folder_stack_preview", "libapp.so", kFolderStackSites, 8};

namespace {
bool StackLoad(uint32_t word, uint32_t opcode, unsigned rt, unsigned rn, uint16_t* field) {
    if ((word & 0xffe00fffu) != (opcode | (rn << 5u) | rt)) return false;
    const unsigned immediate = (word >> 12u) & 0x1ffu;
    if (immediate >= 256u) return false;
    *field = static_cast<uint16_t>(immediate); return true;
}
int StackFrameDisplacement(uint32_t word) {
    const int immediate = static_cast<int>((word >> 12u) & 0x1ffu);
    return immediate < 256 ? immediate : immediate - 512;
}
size_t StackBodySpan(const Image& image,uintptr_t at) {
    if(!IsDartPrologue(image,at))return 0;
    for(size_t i=12;i<4096;i+=4) {
        if(!Contains(image,at+i,4,kFlagRead|kFlagExec))return 0;
        if(InsnAt(image,at+i)==kDartReturn && InsnAt(image,at+i-4)==kDartPopFrame &&
            InsnAt(image,at+i-8)==kDartRestoreFrame)return i+4;
    }
    return 0;
}
size_t StackGetterSpan(const Image& image,uintptr_t at) {
    if(!IsDartPrologue(image,at))return 0;
    for(size_t i=12;i<512;i+=4) {
        if(!Contains(image,at+i,32,kFlagRead|kFlagExec))return 0;
        if(InsnAt(image,at+i)==0xb840f041u && InsnAt(image,at+i+4)==0x8b1c8021u &&
            InsnAt(image,at+i+8)==0x8b050830u && InsnAt(image,at+i+12)==0xb840f200u)return i+32;
    }
    return 0;
}
bool ValidateStackSite(const Image& image,unsigned site,uintptr_t at) {
    const auto span=site==0 ? StackGetterSpan(image,at) : StackBodySpan(image,at);
    if(!span)return false;
    unsigned matches=0,secondary=0;
    for(size_t i=0;i+20<=span;i+=4) {
        const auto word=InsnAt(image,at+i);
        uint16_t field=0;
        if(site==0) {
            if(StackLoad(word,0xb8400000u,2,0,&field))++secondary;
            if(word==0xb840f041u && InsnAt(image,at+i+4)==0x8b1c8021u &&
                InsnAt(image,at+i+8)==0x8b050830u && InsnAt(image,at+i+12)==0xb840f200u)++matches;
        } else if(site==1) {
            uint16_t x=0,padding=0;
            if(StackLoad(word,0xfc400000u,0,2,&x) && StackLoad(InsnAt(image,at+i+4),0xfc400000u,1,2,&padding) &&
                InsnAt(image,at+i+8)==0x1e612802u)++matches;
            if(StackLoad(word,0xb8400000u,1,0,&field)) {
                for(size_t d=4;d<=16 && i+d<span;d+=4) {
                    uint32_t cid=0;if(DecodeAllocationCallCid(image,at+i+d,&cid))++secondary;
                }
            }
        } else if(site==3) {
            if(word!=0xaa0603e2u || (InsnAt(image,at+i+4)&0xffe00fffu)!=0xf80003a6u)continue;
            uintptr_t wrapper=0;
            if(!IsBl(InsnAt(image,at+i+8)) || !DecodeBlTarget(at+i+8,InsnAt(image,at+i+8),&wrapper) ||
                !IsDartPrologue(image,wrapper))continue;
            unsigned fields=0,links=0;
            for(size_t j=0;j+12<=128 && Contains(image,wrapper+j,12,kFlagRead|kFlagExec);j+=4) {
                const auto w=InsnAt(image,wrapper+j);uintptr_t getter=0;
                if(w==kDartReturn)break;
                if((w&0xffe0001fu)==0xd2800011u && InsnAt(image,wrapper+j+4)==0xb8716820u &&
                    InsnAt(image,wrapper+j+8)==0x8b1c8000u)++fields;
                if(IsBl(w) && DecodeBlTarget(wrapper+j,w,&getter) && ValidateStackSite(image,0,getter))++links;
            }
            if(fields==1 && links==1)++matches;
        } else if(site==4) {
            PoolRef pool{};
            if(word==0xb840b020u && InsnAt(image,at+i+4)==0xf81f83a0u &&
                DecodePoolRef(InsnAt(image,at+i+8),InsnAt(image,at+i+12),&pool) && pool.dest_reg==1 &&
                IsBl(InsnAt(image,at+i+16)))++matches;
            if(word==0xd2800004u && InsnAt(image,at+i+4)==0xf81e83a4u && InsnAt(image,at+i+8)==0xeb02009fu &&
                (InsnAt(image,at+i+12)&0xff00001fu)==0x5400000au)++secondary;
        } else if(site==7) {
            PoolRef id{};
            if(i>=8 && DecodePoolRef(InsnAt(image,at+i-8),InsnAt(image,at+i-4),&id) &&
                ((id.dest_reg==2 && word==0xb8017002u && InsnAt(image,at+i+4)==0xf85e83a2u && InsnAt(image,at+i+8)==0xb8017040u) ||
                 (id.dest_reg==1 && word==0xb8017001u && InsnAt(image,at+i+4)==0xf85e03a3u && InsnAt(image,at+i+8)==0xb8017060u)))++matches;
            // The cached builder is saved across the GetBuilder constructor.
            if(word==0xaa0003e3u && InsnAt(image,at+i+4)==0x910082c0u &&
                (InsnAt(image,at+i+8)&0xffe00fffu)==0xf80003a3u && InsnAt(image,at+i+12)==0xb8013060u) {
                const int saved=StackFrameDisplacement(InsnAt(image,at+i+8));
                const auto frame=(InsnAt(image,at+8)>>10)&0xfffu;
                if(saved>=0 || static_cast<unsigned>(-saved)>frame)continue;
                for(size_t d=16;d<=48 && i+d+8<=span;d+=4) {
                    if(InsnAt(image,at+i+d)==0xaa0003e1u &&
                        (InsnAt(image,at+i+d+4)&0xffe00fffu)==0xf84003a0u &&
                        StackFrameDisplacement(InsnAt(image,at+i+d+4))==saved &&
                        InsnAt(image,at+i+d+8)==0xb800f001u)++secondary;
                }
            }
        }
    }
    return matches==1 && ((site==3) || secondary==1);
}
bool FindStackContract(const Image& image,unsigned site,const uint32_t* words,const uint32_t* masks,
                       uintptr_t* output,uint32_t* candidates) {
    uint32_t seed_masks[8]{};
    memcpy(seed_masks,masks,sizeof(seed_masks));
    seed_masks[2]=0xffc003ffu; // Compiler frame allocation is not target identity.
    const BytePattern seed{reinterpret_cast<const uint8_t*>(words),reinterpret_cast<const uint8_t*>(seed_masks),sizeof(seed_masks)};
    uintptr_t offsets[512]{};size_t count=0;uint32_t total=0;*candidates=0;
    if(!CollectBytes(image,seed,offsets,512,&count,&total) || total>512)return false;
    for(size_t i=0;i<count;++i)if(ValidateStackSite(image,site,offsets[i])){*output=offsets[i];++*candidates;}
    return *candidates==1;
}
bool FindStackGetter(const Image& image,uintptr_t* out,uint32_t* n){return FindStackContract(image,0,kStackGetterWords,kStackGetterMasks,out,n);}
bool FindStackProducer(const Image& image,uintptr_t* out,uint32_t* n){return FindStackContract(image,1,kStackProducerWords,kStackProducerMasks,out,n);}
bool FindStackBuilder(const Image& image,uintptr_t* out,uint32_t* n){return FindStackContract(image,3,kStackBuilderWords,kStackBuilderMasks,out,n);}
bool FindStackChildren(const Image& image,uintptr_t* out,uint32_t* n){return FindStackContract(image,4,kStackChildrenWords,kStackChildrenMasks,out,n);}
bool FindStackOwner(const Image& image,uintptr_t* out,uint32_t* n) {
    constexpr uint32_t expanded[] = {0xa9bf79fdu,0xaa0f03fdu,0xd100a1efu,0xaa0103e0u,
        0xf81f83a1u,0xaa0203e1u,0xf81f03a2u,0xd28000c1u};
    constexpr uint32_t masks[] = {~0u,~0u,0xffc003ffu,~0u,~0u,~0u,~0u,~0u};
    uint32_t other=0;
    FindStackContract(image,7,kStackLayoutOwnerWords,kStackLayoutOwnerMasks,out,n);
    FindStackContract(image,7,expanded,masks,out,&other);
    *n+=other;
    return *n==1;
}
bool StackFactoryArguments(const Image& image, uintptr_t factory, size_t span) {
    int saved[2] = {}, argument[2] = {};
    unsigned stores = 0, pairs = 0;
    // The two values are saved before reading the layout enum. Decode their
    // actual frame slots, then require every constructor branch to use both.
    for (size_t i = 0; i < span; i += 4) {
        const auto word = InsnAt(image, factory + i);
        if (word == 0xf8407024u) break;
        if ((word & 0xffe00fffu) != 0xf80003a3u &&
            (word & 0xffe00fffu) != 0xf80003a5u) continue;
        if (stores == 2) return false;
        saved[stores++] = StackFrameDisplacement(word);
    }
    if (stores != 2 || saved[0] >= 0 || saved[1] >= 0 || saved[0] == saved[1]) return false;
    for (size_t i = 0; i + 8 <= span; i += 4) {
        const auto first = InsnAt(image, factory + i);
        const auto second = InsnAt(image, factory + i + 4);
        if ((first & 0xffe00fffu) != 0xf84003a3u ||
            (second & 0xffe00fffu) != 0xf84003a5u) continue;
        const int a = StackFrameDisplacement(first), b = StackFrameDisplacement(second);
        if (!((a == saved[0] && b == saved[1]) || (a == saved[1] && b == saved[0]))) return false;
        if (pairs != 0 && (a != argument[0] || b != argument[1])) return false;
        argument[0] = a; argument[1] = b; ++pairs;
    }
    return pairs >= 2;
}
// The factory has one return per switch case; bound it by control flow.
size_t StackFunctionSpan(const Image& image, uintptr_t at) { return DartBodySpan(image, at, 4096); }
// Evaluate the compiled enum switch for one ordinal and return the allocation
// call of the branch it reaches. Only compare/branch/SMI-check instructions
// may lie on the path; the compiler's tree balancing is therefore irrelevant.
bool StackSelectOrdinal(const Image& image, uintptr_t begin, size_t span, uintptr_t start,
                        int64_t ordinal, uintptr_t* allocation) {
    int64_t lhs = 0, rhs = 0, smi = 0;
    bool flags = false, boxed = false;
    uintptr_t pc = start;
    for (unsigned step = 0; step < 96; ++step) {
        if (pc < begin || pc + 4 > begin + span) return false;
        const auto w = InsnAt(image, pc);
        uint32_t cid = 0;
        if (DecodeAllocationCallCid(image, pc, &cid)) { *allocation = pc; return true; }
        if ((w & 0xffc003ffu) == 0xf100009fu) {          // cmp x4, #imm
            lhs = ordinal; rhs = (w >> 10u) & 0xfffu; flags = true; pc += 4; continue;
        }
        if (w == 0x937f7880u) { smi = ordinal * 2; boxed = true; pc += 4; continue; } // sbfiz x0, x4, #1, #31
        if (w == 0xeb80049fu && boxed) { lhs = ordinal; rhs = smi / 2; flags = true; pc += 4; continue; }
        if ((w & 0xffc003ffu) == 0x7100001fu && boxed) {  // cmp w0, #imm
            lhs = smi; rhs = (w >> 10u) & 0xfffu; flags = true; pc += 4; continue;
        }
        if ((w & 0xff000010u) == 0x54000000u && flags) {
            bool taken = false;
            switch (w & 0xfu) {
                case 0x0: taken = lhs == rhs; break;
                case 0x1: taken = lhs != rhs; break;
                case 0xa: taken = lhs >= rhs; break;
                case 0xb: taken = lhs < rhs; break;
                case 0xc: taken = lhs > rhs; break;
                case 0xd: taken = lhs <= rhs; break;
                default: return false;
            }
            if (!taken) { pc += 4; continue; }
            uintptr_t target = 0;
            if (!DecodeLocalBranch(pc, w, &target)) return false;
            pc = target; continue;
        }
        if ((w & 0xfc000000u) == 0x14000000u) {
            uintptr_t target = 0;
            if (!DecodeLocalBranch(pc, w, &target)) return false;
            pc = target; continue;
        }
        return false;
    }
    return false;
}
// The 2x1 big folder is enum ordinal 24. The ordinal is a semantic switch
// case of this factory, not a launcher version or address.
constexpr int64_t kStackFolder2x1 = 24;
bool StackFactoryBranch(const Image& image, uintptr_t factory, size_t* span_out, uintptr_t* allocation) {
    const auto span = StackFunctionSpan(image, factory);
    if (!span || !MatchBytes(image, factory, kFolderStackSites[2].verify, kFlagRead | kFlagExec) ||
        !StackFactoryArguments(image, factory, span)) return false;
    uintptr_t start = 0; unsigned loads = 0;
    for (size_t i = 0; i < span; i += 4)
        if (InsnAt(image, factory + i) == 0xf8407024u) { start = factory + i + 4; ++loads; } // ldur x4,[x1,#7]
    if (loads != 1 || !StackSelectOrdinal(image, factory, span, start, kStackFolder2x1, allocation)) return false;
    *span_out = span;
    return true;
}
bool FindStackFactory(const Image& image, uintptr_t* out, uint32_t* candidates) {
    uintptr_t offsets[512]{}; size_t count = 0; uint32_t total = 0; *candidates = 0;
    if (!CollectBytes(image, kFolderStackSites[2].verify, offsets, 512, &count, &total) || total > 512) return false;
    for (size_t i = 0; i < count; ++i) {
        size_t span = 0; uintptr_t allocation = 0;
        if (StackFactoryBranch(image, offsets[i], &span, &allocation)) { *out = offsets[i]; ++*candidates; }
    }
    return *candidates == 1;
}
}
size_t FolderStackSiteSpan(const Image& image,unsigned site,uintptr_t offset) {
    if(site>=8)return 0;
    if(site==0)return StackGetterSpan(image,offset);
    if(site==2)return StackFunctionSpan(image,offset);
    if(site==6)return RefreshSpan(image,offset);
    return site==5 ? kFolderStackSites[site].pattern.size : StackBodySpan(image,offset);
}
bool VerifyFolderStackReturn(uintptr_t address) {
    return MatchPatternAtAddress(address, {kStackReturn, nullptr, sizeof(kStackReturn)});
}
bool DecodeFolderStackLayout(const Image& image, uintptr_t getter, uintptr_t producer,
                            uintptr_t factory, uintptr_t builder, uintptr_t children, FolderStackLayout* output) {
    if (output == nullptr) return false;
    size_t factory_span = 0;
    uintptr_t branch_allocation = 0;
    if (!ValidateStackSite(image,0,getter) || !ValidateStackSite(image,1,producer) ||
        !StackFactoryBranch(image, factory, &factory_span, &branch_allocation)) return false;
    if (!ValidateStackSite(image,3,builder) || !ValidateStackSite(image,4,children)) return false;
    const auto getter_span=FolderStackSiteSpan(image,0,getter);
    const auto producer_span=FolderStackSiteSpan(image,1,producer);
    const auto builder_span=FolderStackSiteSpan(image,3,builder);
    const auto children_span=FolderStackSiteSpan(image,4,children);
    FolderStackLayout out{};
    unsigned patch_count = 0, list_count = 0, allocation_count = 0;
    // Derive the return site from the validated indexed compressed-array read,
    // rather than carrying a research-time function-relative address.
    for (size_t i = 0; i + 32 <= getter_span; i += 4) {
        const auto w = InsnAt(image, getter + i);
        uint16_t field = 0;
        if (StackLoad(w, 0xb8400000u, 2, 0, &field)) { out.list = field; ++list_count; }
        if (w == 0xb840f041u && InsnAt(image, getter+i+4) == 0x8b1c8021u &&
            InsnAt(image, getter+i+8) == 0x8b050830u && InsnAt(image, getter+i+12) == 0xb840f200u) {
            out.patch = getter+i+16; ++patch_count;
        }
    }
    // The folder_2x1 branch was selected by evaluating the validated switch.
    if (!DecodeAllocationCallCid(image, branch_allocation, &out.strategy)) return false;
    constexpr uint32_t ld = 0xfc400000u;
    unsigned found = 0;
    uint16_t producer_list = 0, gap_width = 0, gap_height = 0, small_gap_again = 0, small_width_again = 0;
    for (size_t i = 0; i + 12 <= producer_span; i += 4) {
        const auto w = InsnAt(image, producer+i), next = InsnAt(image, producer+i+4);
        const auto third = InsnAt(image, producer+i+8);
        uint16_t a=0, b=0;
        if (StackLoad(w, ld, 0, 2, &a) && StackLoad(next, ld, 1, 2, &b)) {
            if (third == 0x1e612802u) { out.x=a; out.padding_x=b; found |= 1u; }
            if (third == 0x1e612803u) { out.y=a; out.padding_y=b; found |= 2u; }
        }
        if (StackLoad(w, ld, 1, 3, &a) && StackLoad(next, ld, 2, 3, &b) &&
            (third & 0xffe00fffu) == (ld | (29u << 5u) | 3u)) {
            out.large_w=a; out.large_h=b; found |= 4u;
        }
        if (StackLoad(w, ld, 0, 3, &a) && StackLoad(next, ld, 1, 3, &b) && third == 0x1e612802u) {
            out.gap_x=a; gap_width=b; found |= 8u;
        }
        if (StackLoad(w, ld, 0, 3, &a) && StackLoad(next, ld, 1, 3, &b) && third == 0x1e612803u) {
            out.gap_y=a; gap_height=b; found |= 256u;
        }
        if (StackLoad(w, ld, 0, 0, &a) && StackLoad(next, ld, 2, 0, &b) && third == 0x1e622803u) {
            out.small_gap=a; out.small_h=b; found |= 16u;
        }
        if (StackLoad(w, ld, 0, 2, &a) && StackLoad(next, ld, 2, 2, &b) && third == 0x1e622803u) {
            small_gap_again=a; small_width_again=b; found |= 128u;
        }
        if (StackLoad(w, ld, 1, 0, &a)) { out.small_w=a; found |= 32u; }
        if (StackLoad(w, 0xf8400000u, 0, 2, &a) && next == 0xd1000401u && third == 0xeb01007fu) {
            out.count=a; found |= 64u;
        }
        if (StackLoad(w, 0xb8400000u, 1, 0, &a)) {
            producer_list=a;
            // Producer loads its list immediately before the PreviewItemInfo allocator.
            for (size_t distance=4; distance<=16 && i+distance<producer_span; distance+=4)
                if (DecodeAllocationCallCid(image, producer+i+distance, &out.item)) ++allocation_count;
        }
    }
    if (patch_count != 1 || list_count != 1 || allocation_count != 1 ||
        found != 511u || gap_height != out.large_h || producer_list != out.list || gap_width != out.large_w ||
        small_gap_again != out.small_gap || small_width_again != out.small_w || out.strategy == out.item) return false;
    // Layout relations, not a known-ROM displacement list.
    const uint16_t doubles[] = {out.x,out.y,out.padding_x,out.padding_y,out.large_w,out.large_h,
                               out.small_w,out.small_h,out.gap_x,out.gap_y,out.small_gap};
    if (out.count < 7u || out.count % 8u != 7u || out.list < 7u || out.list % 4u != 3u ||
        (out.list < out.count + 8u && out.count < out.list + 4u)) return false;
    for (unsigned i=0;i<sizeof(doubles)/sizeof(doubles[0]);++i) {
        if (doubles[i] < 7u || doubles[i] % 8u != 7u) return false;
        if ((doubles[i] < out.list + 4u && out.list < doubles[i] + 8u) ||
            (doubles[i] < out.count + 8u && out.count < doubles[i] + 8u)) return false;
        for (unsigned j=0;j<i;++j) if (doubles[i] == doubles[j]) return false;
    }

    unsigned count_sites=0, loop_sites=0, controller_links=0;
    for (size_t i=0;i+36<=children_span;i+=4) {
        const auto w=InsnAt(image,children+i);
        PoolRef pool{};
        if (w==0xb840b020u && InsnAt(image,children+i+4)==0xf81f83a0u &&
            DecodePoolRef(InsnAt(image,children+i+8),InsnAt(image,children+i+12),&pool) &&
            pool.dest_reg==1 && IsBl(InsnAt(image,children+i+16))) {
            out.children_count=children+i+20; ++count_sites;
        }
        if (w==0xd2800004u && InsnAt(image,children+i+4)==0xf81e83a4u &&
            InsnAt(image,children+i+8)==0xeb02009fu &&
            (InsnAt(image,children+i+12)&0xff00001fu)==0x5400000au) {
            out.children_loop=children+i+16; ++loop_sites;
        }
    }
    // The builder calls controller.previewIconInfo. Follow that wrapper to the
    // already resolved strategy getter, decoding its controller field operand.
    for (size_t i=0;i+12<=builder_span;i+=4) {
        if (InsnAt(image,builder+i)!=0xaa0603e2u || InsnAt(image,builder+i+4)!=0xf81f03a6u) continue;
        const auto call=InsnAt(image,builder+i+8); uintptr_t wrapper=0;
        if (!IsBl(call) || !DecodeBlTarget(builder+i+8,call,&wrapper) || !IsDartPrologue(image,wrapper)) return false;
        unsigned fields=0, links=0;
        for (size_t j=0;j+12<=128 && Contains(image,wrapper+j,12,kFlagRead|kFlagExec);j+=4) {
            const auto word=InsnAt(image,wrapper+j);
            if (word==kDartReturn) break;
            if ((word&0xffe0001fu)==0xd2800011u &&
                InsnAt(image,wrapper+j+4)==0xb8716820u && InsnAt(image,wrapper+j+8)==0x8b1c8000u) {
                out.controller_strategy=static_cast<uint16_t>((word>>5u)&0xffffu); ++fields;
            }
            uintptr_t destination=0;
            if (IsBl(word) && DecodeBlTarget(wrapper+j,word,&destination) && destination==getter) ++links;
        }
        if (fields==1 && links==1) ++controller_links;
    }
    if (count_sites!=1 || loop_sites!=1 || controller_links!=1 ||
        out.controller_strategy<7 || out.controller_strategy%4!=3 || out.controller_strategy>4095) return false;
    // The output-list allocator receives unboxed length in x2. Its entry kills
    // x0 before use, so the source SMI may remain unchanged in the caller's x0.
    uint8_t rt=0, rn=0; uint32_t immediate=0; uintptr_t allocator=0;
    const auto allocation_call=InsnAt(image,out.children_count+20);
    if (!IsLdrImm(InsnAt(image,out.children_count+16),&rt,&rn,&immediate) || rt!=1 || rn!=27 ||
        !IsBl(allocation_call) || !DecodeBlTarget(out.children_count+20,allocation_call,&allocator) ||
        !IsDartPrologue(image,allocator) || !Contains(image,allocator,28,kFlagRead|kFlagExec) ||
        InsnAt(image,allocator+12)!=0xaa0103e0u || InsnAt(image,allocator+20)!=0xaa0203e1u) return false;
    // All big-folder variants share a constructor; the normal 1x1 layout uses
    // another constructor. Follow the verified 2x1 branch to identify the family,
    // then decode each member CID from its own current-image allocation stub.
    uintptr_t common_ctor=0;
    const auto ctor_after=[&](uintptr_t call,uintptr_t* ctor) {
        for(size_t d=4;d<=48 && call+d+4<=factory+factory_span;d+=4) {
            const auto w=InsnAt(image,call+d);
            if(!IsBl(w)) continue;
            return DecodeBlTarget(call+d,w,ctor) && IsDartPrologue(image,*ctor);
        }
        return false;
    };
    if(!ctor_after(branch_allocation,&common_ctor)) return false;
    if(!common_ctor || !Contains(image,common_ctor,48,kFlagRead|kFlagExec)) return false;
    // Big-folder constructor initializes five independent primitive double slots.
    unsigned initialized=0;
    for(size_t j=8;j<28;j+=4)
        if((InsnAt(image,common_ctor+j)&0xffe00fffu)==0xf800003fu) ++initialized;
    if(initialized!=5 || !IsBl(InsnAt(image,common_ctor+28))) return false;
    for(size_t i=0;i+4<=factory_span;i+=4) {
        uint32_t cid=0;uintptr_t ctor=0;
        if(!DecodeAllocationCallCid(image,factory+i,&cid) || !ctor_after(factory+i,&ctor) || ctor!=common_ctor) continue;
        for(unsigned j=0;j<out.strategy_count;++j) if(out.strategies[j]==cid) return false;
        if(out.strategy_count>=sizeof(out.strategies)/sizeof(out.strategies[0])) return false;
        out.strategies[out.strategy_count++]=cid;
    }
    bool family_member=false;
    for(unsigned i=0;i<out.strategy_count;++i) family_member |= out.strategies[i]==out.strategy;
    if(!family_member || out.strategy_count<2) return false;
    *output=out;
    return true;
}

bool VerifyFolderStackChildren(uintptr_t address, bool loop) {
    return MatchPatternAtAddress(address,{loop ? kStackLoopWindow : kStackCountWindow,nullptr,16});
}

// The frame wrapper calls the scheduler and returns null after transient callbacks,
// before build/layout. Refresh is an original zero-argument Dart body (receiver unused).
// Both functions must match; no Dart call from a C++ frame or synthetic GC frame.
bool DecodeFolderStackRefresh(const Image& image, uintptr_t frame, uintptr_t refresh, uintptr_t owner,
                             FolderStackLayout* out, const uint8_t* identity) {
    const size_t refresh_span=RefreshSpan(image,refresh);
    if (!out || !MatchBytes(image,frame,kFolderStackSites[5].pattern,kFlagRead|kFlagExec) ||
        !refresh_span ||
        !ValidateStackSite(image,7,owner)) return false;
    unsigned returns=0;
    for(size_t i=4;i+16<=sizeof(kStackFrameWords);i+=4) {
        if (!IsBl(InsnAt(image,frame+i-4))) continue;
        // Patched epilogue bytes are checked separately by the owner at installation.
        if (i+16==sizeof(kStackFrameWords)) {
            uintptr_t begin=0;
            if (!DecodeBlTarget(frame+i-4,InsnAt(image,frame+i-4),&begin) ||
                !MatchBytes(image,begin,{reinterpret_cast<const uint8_t*>(kStackBeginWords),
                    reinterpret_cast<const uint8_t*>(kStackBeginMasks),sizeof(kStackBeginWords)},kFlagRead|kFlagExec)) return false;
            out->frame_return=frame+i; ++returns;
        }
    }
    // Decode the first model singleton slot, guarding it before any initialization.
    uint8_t rt=0,rn=0; uint32_t offset=0;
    if (InsnAt(image,refresh+12)!=0xf9403f40u ||
        !IsLdrImm(InsnAt(image,refresh+16),&rt,&rn,&offset) || rt!=0 || rn!=0 ||
        offset==0 || offset>4095) return false;
    out->model_slot=offset*8u;
    // The native method handles all folders and only notifies preview listeners.
    // Guard the DI singleton as well; do not initialize it from a background isolate.
    unsigned singleton=0;
    for(size_t i=20;i+8<refresh_span;i+=4) {
        if (InsnAt(image,refresh+i)!=0xf9403f40u ||
            !IsLdrImm(InsnAt(image,refresh+i+4),&rt,&rn,&offset) || rt!=0 || rn!=0) continue;
        out->registry_slot=offset*8u; ++singleton; break;
    }
    if (returns!=1 || singleton!=1 || out->registry_slot==0 || out->registry_slot%8 ||
        out->registry_slot>65528 || out->registry_slot==out->model_slot) return false;
    const auto owner_span=FolderStackSiteSpan(image,7,owner);
    unsigned ids=0, windows=0, exits=0;
    for(size_t i=8;i+4<=owner_span;i+=4) {
        PoolRef id{};
        if(DecodePoolRef(InsnAt(image,owner+i-8),InsnAt(image,owner+i-4),&id) &&
           (id.dest_reg==1 || id.dest_reg==2) && InsnAt(image,owner+i)==(0xb8017000u|id.dest_reg)) {
            out->layout_id_pool=id.add_bytes+id.ldr_offset; ++ids;
        }
    }
    // Allocation of the original single-ID array precedes this window. The
    // following native stores/calls remain untouched, including Dart barriers.
    for(size_t i=20;i+24<=refresh_span;i+=4) {
        if(InsnAt(image,refresh+i-20)==0xaa1603e1u &&
           InsnAt(image,refresh+i-16)==0xd2800042u &&
           (InsnAt(image,refresh+i-12)&0xffe00fffu)==0xf80003a0u &&
           IsBl(InsnAt(image,refresh+i-8)) &&
           (InsnAt(image,refresh+i-4)&0xffe00fffu)==0xf80003a0u) {
            out->refresh_id=refresh+i; ++windows;
        }
        // Shared normal/catch join is the sole null-return epilogue at the end
        // of the function's main body, followed by a cold collection error path.
        if(i+20<refresh_span &&
           InsnAt(image,refresh+i+16)==0xaa0303e1u &&
           InsnAt(image,refresh+i+20)==0xaa0403e0u &&
           IsBl(InsnAt(image,refresh+i-4))) {
            out->refresh_return=refresh+i; ++exits;
        }
    }
    if(ids!=1 || windows!=1 || exits!=1) return false;
    // Read the original pool offsets before installation. They are only used by
    // the identity shim; a relocated contract must decode them from new code.
    const auto identity_word=[&](size_t i) {
        uint32_t w=0;
        if(identity) memcpy(&w,identity+i,4); else w=InsnAt(image,out->refresh_id+i);
        return w;
    };
    PoolRef original{};
    if(!DecodePoolRef(identity_word(0),identity_word(4),&original) || original.dest_reg!=16 ||
       identity_word(8)!=0xb800f010u ||
       !IsLdrImm(identity_word(12),&rt,&rn,&offset) || rt!=1 || rn!=27) return false;
    out->preview_id_pool=original.add_bytes+original.ldr_offset; out->typeargs_pool=offset*8u;
    out->refresh=refresh;
    return true;
}
bool VerifyFolderStackFrame(uintptr_t address) {
    constexpr uint8_t bytes[]={0xe0,0x03,0x16,0xaa,0xef,0x03,0x1d,0xaa,0xfd,0x79,0xc1,0xa8,0xc0,0x03,0x5f,0xd6};
    return MatchPatternAtAddress(address,{bytes,nullptr,sizeof(bytes)});
}

bool VerifyFolderStackIdentity(const Image& image, uintptr_t address, const FolderStackLayout& layout) {
    PoolRef id{}; uint8_t rt=0,rn=0; uint32_t offset=0;
    return DecodePoolRef(InsnAt(image,address),InsnAt(image,address+4),&id) &&
        id.dest_reg==16 && id.add_bytes+id.ldr_offset==layout.preview_id_pool &&
        InsnAt(image,address+8)==0xb800f010u &&
        IsLdrImm(InsnAt(image,address+12),&rt,&rn,&offset) && rt==1 && rn==27 && offset*8u==layout.typeargs_pool;
}
