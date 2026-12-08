package com.takekazex.hypertweak.hook.base.dex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MethodDescriptorCodecTest {
    private val loader = MethodDescriptorCodecTest::class.java.classLoader!!

    @Test
    fun `round trips instance method`() {
        val method = String::class.java.getDeclaredMethod("substring", Int::class.javaPrimitiveType!!)
        val descriptor = MethodDescriptorCodec.descriptor(method)

        assertEquals("Ljava/lang/String;->substring(I)Ljava/lang/String;", descriptor)
        assertEquals(method, MethodDescriptorCodec.method(descriptor, loader))
    }

    @Test
    fun `rejects malformed descriptors`() {
        assertNull(MethodDescriptorCodec.method("", loader))
        assertNull(MethodDescriptorCodec.method("Ljava/lang/String;", loader))
        assertNull(MethodDescriptorCodec.method("Ljava/lang/String;->substring", loader))
        assertNull(MethodDescriptorCodec.method("Ljava/lang/String;->substring(I", loader))
        assertNull(MethodDescriptorCodec.method("Ldoes/not/Exist;->x()V", loader))
        assertNull(MethodDescriptorCodec.method("Ljava/lang/String;->doesNotExist()V", loader))
    }

}
