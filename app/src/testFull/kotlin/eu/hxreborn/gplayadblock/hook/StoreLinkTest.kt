package eu.hxreborn.gplayadblock.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreLinkTest {
    private fun root(
        path: String?,
        scheme: String = "https",
        host: String = "play.google.com",
        hasQuery: Boolean = false,
    ) = StoreLink.opensTabRoot(scheme, host, path, hasQuery)

    @Test
    fun `a link to a store tab root opens no sheet`() {
        assertTrue(root("/store/apps"))
        assertTrue(root("/store/apps/"))
        assertTrue(root("/store"))
        assertTrue(root("/store/games"))
        assertTrue(root("/store/apps", scheme = "http"))
    }

    @Test
    fun `a link to an app or a page keeps the sheet recovery`() {
        assertFalse(root("/store/apps/details", hasQuery = true))
        assertFalse(root("/store/apps/details"))
        assertFalse(root("/store/apps/category/GAME"))
        assertFalse(root("/store/search", hasQuery = true))
        assertFalse(root("/store/apps", hasQuery = true))
        assertFalse(root(null))
    }

    @Test
    fun `only the store host counts`() {
        assertFalse(root("/store/apps", host = "example.com"))
        assertFalse(root("/store/apps", scheme = "market"))
    }
}
