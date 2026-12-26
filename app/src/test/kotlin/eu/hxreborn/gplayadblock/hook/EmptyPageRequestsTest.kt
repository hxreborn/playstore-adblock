package eu.hxreborn.gplayadblock.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyPageRequestsTest {
    private val requests = EmptyPageRequests(limit = 3, placeholderRequests = 1)
    private val stream = Any()

    private fun publishEmpty() =
        requests.next(stream, childCount = 0, hasMore = true, failed = false)

    private fun empty() = publishEmpty().also { requests.started(stream) }

    private fun failedEmpty() =
        requests
            .next(stream, childCount = 0, hasMore = true, failed = true)
            .also { requests.started(stream) }

    @Test
    fun `an empty page with more pages asks for the next one`() {
        assertEquals(1, empty())
    }

    @Test
    fun `a page with shelves and the last page ask for nothing`() {
        assertNull(requests.next(stream, childCount = 3, hasMore = true, failed = false))
        assertNull(requests.next(stream, childCount = 3, hasMore = true, failed = true))
        assertNull(requests.next(stream, childCount = 0, hasMore = false, failed = false))
        assertNull(requests.next(stream, childCount = 0, hasMore = false, failed = true))
    }

    @Test
    fun `a failed empty page is asked for again up to the limit`() {
        assertEquals(1, empty())
        assertEquals(listOf(2, 3, null), List(3) { failedEmpty() })
        requests.next(stream, childCount = 1, hasMore = true, failed = false)
        assertEquals(1, failedEmpty())
    }

    @Test
    fun `a waiting request is dropped when shelves arrive or the results end`() {
        publishEmpty()
        requests.next(stream, childCount = 1, hasMore = true, failed = false)
        assertFalse(requests.started(stream))
        publishEmpty()
        requests.next(stream, childCount = 0, hasMore = false, failed = false)
        assertFalse(requests.started(stream))
        publishEmpty()
        assertTrue(requests.started(stream))
    }

    @Test
    fun `retries wait longer each time up to thirty seconds`() {
        assertEquals(
            listOf(2_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L),
            (1..7).map(EmptyPageLoader::retryDelayMillis),
        )
    }

    @Test
    fun `an empty page published again before its request runs counts once`() {
        assertEquals(1, publishEmpty())
        assertNull(publishEmpty())
        requests.started(stream)
        assertEquals(2, publishEmpty())
    }

    @Test
    fun `a stream that stays empty stops at the limit until a shelf arrives`() {
        assertEquals(listOf(1, 2, 3, null, null), List(5) { empty() })
        requests.next(stream, childCount = 1, hasMore = true, failed = false)
        assertEquals(1, empty())
    }

    @Test
    fun `the placeholder is back before the last request is made`() {
        repeat(2) { empty() }
        assertFalse(requests.isRunningOut())
        assertEquals(3, empty())
        assertTrue(requests.isRunningOut())
        empty()
        assertTrue(requests.isRunningOut())
    }

    @Test
    fun `a shelf or the end of the results switches the placeholder off again`() {
        repeat(3) { empty() }
        requests.next(stream, childCount = 1, hasMore = true, failed = false)
        assertFalse(requests.isRunningOut())
        repeat(3) { empty() }
        requests.next(stream, childCount = 0, hasMore = false, failed = false)
        assertFalse(requests.isRunningOut())
    }

    @Test
    fun `a failed request stops only its own stream until a shelf arrives`() {
        assertEquals(1, empty())
        requests.giveUp(stream)
        assertNull(empty())
        assertTrue(requests.isRunningOut())
        assertEquals(1, requests.next(Any(), childCount = 0, hasMore = true, failed = false))
        requests.next(stream, childCount = 1, hasMore = true, failed = false)
        assertFalse(requests.isRunningOut())
        assertEquals(1, empty())
    }

    @Test
    fun `one stream running out does not use up the requests of another`() {
        repeat(3) { empty() }
        assertEquals(1, requests.next(Any(), childCount = 0, hasMore = true, failed = false))
    }
}
