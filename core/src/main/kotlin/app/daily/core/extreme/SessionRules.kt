package app.daily.core.extreme

/** Time rules of an extreme session. Times are wall-clock millis so they survive a reboot. */
object SessionRules {
    /** A phone left ringing alone stops by itself after this long. */
    const val SAFETY_CAP_MS = 30 * 60 * 1000L

    /**
     * Whether a session that began ringing at [ringingSince] (0 = none) is still owed at [now].
     * A session cut off by a reboot, an update or a crash resumes only inside its safety cap; an older
     * one is over. A start time in the future means the clock was changed, and is treated as over too.
     */
    fun isStillOwed(ringingSince: Long, now: Long): Boolean =
        ringingSince != 0L && now - ringingSince in 0..SAFETY_CAP_MS

    fun capReached(ringingSince: Long, now: Long): Boolean = now - ringingSince > SAFETY_CAP_MS
}
