package com.nurva.app.ui.activities

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationLayoutPolicyTest {
    @Test
    fun usesCompactLayoutBelowWideLayoutBreakpoint() {
        assertFalse(usesWideLayout(599))
    }

    @Test
    fun usesExpandedLayoutAtWideLayoutBreakpoint() {
        assertTrue(usesWideLayout(600))
    }
}
