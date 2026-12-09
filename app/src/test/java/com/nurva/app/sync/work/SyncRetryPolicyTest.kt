package com.nurva.app.sync.work

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncRetryPolicyTest {
    @Test fun exponentialBackoffStopsAtCap() {
        assertEquals(15_000L, SyncRetryPolicy.delayMillis(0))
        assertEquals(30_000L, SyncRetryPolicy.delayMillis(1))
        assertEquals(60_000L, SyncRetryPolicy.delayMillis(2))
        assertEquals(SyncRetryPolicy.DEFAULT_MAX_DELAY_MS, SyncRetryPolicy.delayMillis(30))
    }

    @Test fun nextAttemptTimestampPersistsTheExponentialDelay() {
        assertEquals(115_000L, SyncRetryPolicy.nextAttemptAtMillis(100_000L, 0))
        assertEquals(130_000L, SyncRetryPolicy.nextAttemptAtMillis(100_000L, 1))
        assertEquals(
            100_000L + SyncRetryPolicy.DEFAULT_MAX_DELAY_MS,
            SyncRetryPolicy.nextAttemptAtMillis(100_000L, 30)
        )
    }

    @Test fun nextAttemptTimestampSaturatesInsteadOfOverflowing() {
        assertEquals(
            Long.MAX_VALUE,
            SyncRetryPolicy.nextAttemptAtMillis(Long.MAX_VALUE - 10_000L, 0)
        )
    }
}
