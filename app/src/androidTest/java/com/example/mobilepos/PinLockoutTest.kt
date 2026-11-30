package com.example.mobilepos

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mobilepos.util.Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinLockoutTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = Prefs(ctx)

    @After fun reset() = ctx.getSharedPreferences("settings", 0).edit().clear().commit().let { }

    @Test fun locksOutAfterFiveWrongTries() {
        prefs.setPin("4321")
        repeat(4) { assertFalse(prefs.checkPin("0000")) }
        assertEquals(0, prefs.pinWaitMillis())          // 4 misses: no wait yet
        assertTrue(prefs.checkPin("4321"))              // right PIN resets the count
        repeat(5) { assertFalse(prefs.checkPin("0000")) }
        assertTrue(prefs.pinWaitMillis() in 25_000..30_000) // 5th miss: 30s lock
        assertFalse(prefs.checkPin("4321"))             // even the right PIN waits
    }
}
