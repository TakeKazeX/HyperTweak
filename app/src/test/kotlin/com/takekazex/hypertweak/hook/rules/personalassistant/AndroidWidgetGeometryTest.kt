package com.takekazex.hypertweak.hook.rules.personalassistant

import org.junit.Assert.*
import org.junit.Test

class AndroidWidgetGeometryTest {
    @Test fun `reported 4 by 2 providers remain 4 by 2 at different density and cell sizes`() {
        assertEquals(AndroidWidgetGeometry.Span(4, 2), AndroidWidgetGeometry.span(4, 2, 1000, 420, 280))
        assertEquals(AndroidWidgetGeometry.Span(4, 2), AndroidWidgetGeometry.span(4, 2, 750, 315, 210))
    }
    @Test fun `old providers without target cells use native pixel geometry with ceiling`() {
        assertEquals(AndroidWidgetGeometry.Span(4, 2), AndroidWidgetGeometry.span(0, 0, 1000, 420, 280))
        assertEquals(AndroidWidgetGeometry.Span(2, 2), AndroidWidgetGeometry.span(0, 0, 281, 281, 280))
        assertEquals(AndroidWidgetGeometry.Span(1, 1), AndroidWidgetGeometry.span(0, 0, 0, 0, 280))
    }
}
