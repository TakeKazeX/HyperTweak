package com.takekazex.hypertweak.hook.rules.systemui.icon

/**
 * The values a per-frame check read last time, overwritten in place: [begin], add every value in
 * a fixed order, then [end] reports whether any value or the count differed. No per-frame lists.
 */
internal class FrameInputs {
    private var ints = IntArray(32)
    private var refs = arrayOfNulls<Any>(16)
    private var intCount = 0
    private var refCount = 0
    private var intCursor = 0
    private var refCursor = 0
    private var changed = false

    fun begin() { intCursor = 0; refCursor = 0; changed = false }

    fun add(value: Float) = add(value.toBits())

    fun add(value: Int) {
        if (intCursor == ints.size) ints = ints.copyOf(ints.size * 2)
        if (intCursor >= intCount || ints[intCursor] != value) { ints[intCursor] = value; changed = true }
        intCursor++
    }

    fun addRef(value: Any?) {
        if (refCursor == refs.size) refs = refs.copyOf(refs.size * 2)
        if (refCursor >= refCount || refs[refCursor] != value) { refs[refCursor] = value; changed = true }
        refCursor++
    }

    fun end(): Boolean {
        if (intCursor != intCount || refCursor != refCount) changed = true
        // Drop references past the new end so a shrunken source releases its old values.
        for (index in refCursor until refCount) refs[index] = null
        intCount = intCursor
        refCount = refCursor
        return changed
    }
}
