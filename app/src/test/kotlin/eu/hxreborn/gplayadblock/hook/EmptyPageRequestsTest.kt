package eu.hxreborn.gplayadblock.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmptyPageRequestsTest {
    private val requests = EmptyPageRequests(limit = 2)
    private val stream = Any()

    @Test
    fun `an empty page with more pages asks for the next one`() {
        assertEquals(1, requests.next(stream, childCount = 0, hasMore = true, failed = false))
    }

    @Test
    fun `a page with shelves, the last page and a failed page ask for nothing`() {
        assertNull(requests.next(stream, childCount = 3, hasMore = true, failed = false))
        assertNull(requests.next(stream, childCount = 0, hasMore = false, failed = false))
        assertNull(requests.next(stream, childCount = 0, hasMore = true, failed = true))
    }

    @Test
    fun `a stream that stays empty stops at the limit until a shelf arrives`() {
        fun empty() = requests.next(stream, childCount = 0, hasMore = true, failed = false)
        assertEquals(listOf(1, 2, null, null), List(4) { empty() })
        requests.next(stream, childCount = 1, hasMore = true, failed = false)
        assertEquals(1, empty())
    }
}
