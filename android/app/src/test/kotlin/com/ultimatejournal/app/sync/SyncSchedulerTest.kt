package com.ultimatejournal.app.sync

import androidx.work.BackoffPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncSchedulerTest {
    // I1: a transient failure retries every 30 s (linear), not with exponential backoff up to 5 h.
    @Test fun requestsUseShortLinearBackoff() {
        for (delay in listOf(0L, 10L)) {
            val spec = SyncScheduler.request(delay).workSpec
            assertEquals(BackoffPolicy.LINEAR, spec.backoffPolicy)
            assertEquals(30_000L, spec.backoffDelayDuration)
            assertEquals(delay * 1000, spec.initialDelay)
        }
    }
}
