package app.daily.core.extreme

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionRulesTest {
    private val start = 1_800_000_000_000L
    private val cap = SessionRules.SAFETY_CAP_MS

    @Test
    fun `no session is never owed`() {
        assertFalse(SessionRules.isStillOwed(ringingSince = 0, now = start))
    }

    @Test
    fun `a session is owed until its safety cap`() {
        assertTrue(SessionRules.isStillOwed(start, now = start))
        assertTrue(SessionRules.isStillOwed(start, now = start + cap))
        assertFalse(SessionRules.isStillOwed(start, now = start + cap + 1))
    }

    @Test
    fun `a session from days ago is over`() {
        assertFalse(SessionRules.isStillOwed(start, now = start + 3 * 24 * 60 * 60 * 1000L))
    }

    @Test
    fun `a start time in the future is treated as over`() {
        assertFalse(SessionRules.isStillOwed(start, now = start - 1))
    }

    @Test
    fun `cap is reached only after the full cap has passed`() {
        assertFalse(SessionRules.capReached(start, now = start + cap))
        assertTrue(SessionRules.capReached(start, now = start + cap + 1))
    }
}
