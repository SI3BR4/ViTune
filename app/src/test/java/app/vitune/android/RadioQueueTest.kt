package app.vitune.android

import app.vitune.android.utils.RadioQueue

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RadioQueueTest {
    @Test fun overlappingPagesDoNotRepeatSongsOrRestartAfterExhaustion() = runBlocking {
        val requests = mutableListOf<String?>()
        val queue = RadioQueue<String>(id = { it }) { token ->
            requests.add(token)
            when (token) {
                null -> RadioQueue.Page(listOf("seed", "next", "next"), "page2")
                else -> RadioQueue.Page(listOf("seed", "next", "third"), null)
            }
        }
        assertEquals(listOf("seed", "next"), queue.process())
        assertEquals(listOf("third"), queue.process())
        repeat(3) { assertTrue(queue.process().isEmpty()) }
        assertEquals(listOf(null, "page2"), requests)
    }

    @Test fun failedContinuationCanRetryWithoutReturningToSeed() = runBlocking {
        var attempts = 0
        val queue = RadioQueue<String>(id = { it }) { token ->
            when {
                token == null -> RadioQueue.Page(listOf("seed"), "page2")
                attempts++ == 0 -> null
                else -> RadioQueue.Page(listOf("next"), null)
            }
        }
        assertEquals(listOf("seed"), queue.process())
        assertTrue(queue.process().isEmpty())
        assertEquals(listOf("next"), queue.process())
    }

    @Test fun repeatedContinuationStopsInsteadOfCyclingPages() = runBlocking {
        var calls = 0
        val queue = RadioQueue<String>(id = { it }) { _ ->
            calls++
            RadioQueue.Page(listOf("song$calls"), "same-token")
        }
        queue.process()
        queue.process()
        assertTrue(queue.process().isEmpty())
        assertEquals(2, calls)
    }

    @Test fun simultaneousRequestsConsumeDifferentPages() = runBlocking {
        val tokens = mutableListOf<String?>()
        val queue = RadioQueue<String>(id = { it }) { token ->
            tokens.add(token)
            delay(20)
            if (token == null) RadioQueue.Page(listOf("seed"), "page2")
            else RadioQueue.Page(listOf("next"), null)
        }
        val first = async { queue.process() }
        val second = async { queue.process() }
        assertEquals(listOf("seed", "next"), first.await() + second.await())
        assertEquals(listOf(null, "page2"), tokens)
    }
}
