package com.shiti.quiz.core

import kotlin.test.Test
import kotlin.test.assertEquals

class CoreMarkerTest {
    @Test
    fun markerHasStableVersion() {
        assertEquals("kmp-core-0.1", CoreMarker.VERSION)
    }
}
