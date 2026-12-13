package com.ultimatejournal.app.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncUntilCleanTest {
    @Test fun stopsAfterOnePassWhenClean() = runBlocking {
        var passes = 0
        syncUntilClean(3, { 0 }) { passes++ }
        assertEquals(1, passes)
    }

    @Test fun repeatsWhilePending() = runBlocking {
        var passes = 0
        val pending = ArrayDeque(listOf(2, 0))
        syncUntilClean(3, { pending.removeFirst() }) { passes++ }
        assertEquals(2, passes)
    }

    @Test fun neverExceedsMaxPasses() = runBlocking {
        var passes = 0
        syncUntilClean(3, { 5 }) { passes++ }
        assertEquals(3, passes)
    }
}
