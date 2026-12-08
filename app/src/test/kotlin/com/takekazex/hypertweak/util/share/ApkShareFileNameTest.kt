package com.takekazex.hypertweak.util.share

import org.junit.Assert.assertEquals
import org.junit.Test

class ApkShareFileNameTest {
    @Test fun keepsUnicodeAndUsesThePackageWhenTheLabelIsBlank() {
        assertEquals("我的应用_2.0.apk", apkShareFileName("我的应用", "example.app", "2.0"))
        assertEquals("example.app.apk", apkShareFileName(" .. ", "example.app", null))
    }

    @Test fun removesSeparatorsAndControlCharactersFromBothParts() {
        assertEquals("a_b_1_2_.apk", apkShareFileName("a/b", "example.app", "1\\2\u0000"))
    }

}
