package com.mir.mirtune

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {
    @Test fun versionsAreComparedByNumber() {
        assertTrue(isNewer("v1.1", "1.0"))
        assertTrue(isNewer("v1.10", "1.9"))
        assertTrue(isNewer("1.0.1", "1.0"))
        assertFalse(isNewer("v1.0", "1.0"))
        assertFalse(isNewer("v1.0", "1.1"))
        assertFalse(isNewer("bozuk", "1.0"))
    }
}
