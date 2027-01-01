package eu.hxreborn.gplayadblock.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemovableNodesTest {
    private fun parent(
        vararg childIds: String,
        paginated: Boolean = false,
    ) = RemovableNodes.Parent(childIds.toList(), paginated)

    @Test
    fun `a sponsored node no parent references is still removed`() {
        val removable =
            RemovableNodes.select(
                removableIds = setOf("shelf"),
                parents = mapOf("shelf" to parent("card1", "card2")),
            )

        assertEquals(setOf("shelf"), removable)
    }

    @Test
    fun `an expansion whose unreferenced root is sponsored is removed whole`() {
        val cards = List(5) { index -> "card$index" }
        val removable =
            RemovableNodes.select(
                removableIds = (cards + "shelf").toSet(),
                parents = mapOf("shelf" to RemovableNodes.Parent(cards, paginated = false)),
            )

        assertEquals((cards + "shelf").toSet(), removable)
    }

    @Test
    fun `a parent whose children are all sponsored collapses`() {
        val removable =
            RemovableNodes.select(
                removableIds = setOf("card1", "card2"),
                parents = mapOf("shelf" to parent("card1", "card2")),
            )

        assertEquals(setOf("card1", "card2", "shelf"), removable)
    }

    @Test
    fun `a parent keeping one organic child survives`() {
        val removable =
            RemovableNodes.select(
                removableIds = setOf("card1"),
                parents = mapOf("shelf" to parent("card1", "organic")),
            )

        assertEquals(setOf("card1"), removable)
    }

    @Test
    fun `a paginated parent survives even when every loaded child is sponsored`() {
        val removable =
            RemovableNodes.select(
                removableIds = setOf("card1", "card2"),
                parents = mapOf("shelf" to parent("card1", "card2", paginated = true)),
            )

        assertEquals(setOf("card1", "card2"), removable)
    }

    private fun emptied(
        shelf: RemovableNodes.Parent<String>,
        removable: Set<String>,
        rootChildIds: List<String> = listOf("shelf"),
        loadedIds: Set<String> = shelf.childIds.toSet(),
    ) = RemovableNodes.emptiedShelves(
        rootChildIds,
        loadedIds,
        removable,
        mapOf("shelf" to shelf),
    ) { it.startsWith("promotion") }

    @Test
    fun `a stored shelf is judged by the cards loaded with the page`() {
        val shelf = parent("promotion1", "promotion2", "later", paginated = true)

        assertEquals(
            setOf("shelf"),
            emptied(
                shelf,
                setOf("promotion1", "promotion2"),
                loadedIds = setOf("shelf", "promotion1", "promotion2"),
            ),
        )
    }

    @Test
    fun `a shelf with no loaded card is not emptied`() {
        val shelf = parent("later", paginated = true)

        assertEquals(emptySet<String>(), emptied(shelf, emptySet(), loadedIds = setOf("shelf")))
    }

    @Test
    fun `a shelf that can load more is emptied when its promotions are all removed`() {
        val shelf = parent("promotion1", "promotion2", paginated = true)

        assertEquals(setOf("shelf"), emptied(shelf, setOf("promotion1", "promotion2")))
    }

    @Test
    fun `a shelf with promotions and ads is emptied when both are removed`() {
        val shelf = parent("promotion1", "ad", paginated = true)

        assertEquals(setOf("shelf"), emptied(shelf, setOf("promotion1", "ad")))
    }

    @Test
    fun `a shelf keeping one card is not emptied`() {
        val shelf = parent("promotion1", "organic", paginated = true)

        assertEquals(emptySet<String>(), emptied(shelf, setOf("promotion1")))
    }

    @Test
    fun `a shelf that can load more and held only ads is not emptied`() {
        val shelf = parent("ad1", "ad2", paginated = true)

        assertEquals(emptySet<String>(), emptied(shelf, setOf("ad1", "ad2")))
    }

    @Test
    fun `a later page of a shelf leaves the shelf in place`() {
        val shelf = parent("promotion1", paginated = true)

        assertEquals(
            emptySet<String>(),
            emptied(shelf, setOf("promotion1"), rootChildIds = emptyList()),
        )
    }

    @Test
    fun `a parent with no children survives`() {
        val removable =
            RemovableNodes.select(
                removableIds = setOf("card1"),
                parents = mapOf("empty" to parent(), "shelf" to parent("card1")),
            )

        assertEquals(setOf("card1", "shelf"), removable)
    }

    @Test
    fun `collapse reaches a grandparent`() {
        val removable =
            RemovableNodes.select(
                removableIds = setOf("card"),
                parents =
                    mapOf(
                        "page" to parent("shelf"),
                        "shelf" to parent("card"),
                    ),
            )

        assertEquals(setOf("card", "shelf", "page"), removable)
    }

    @Test
    fun `a paginated grandparent stops the collapse`() {
        val removable =
            RemovableNodes.select(
                removableIds = setOf("card"),
                parents =
                    mapOf(
                        "page" to parent("shelf", paginated = true),
                        "shelf" to parent("card"),
                    ),
            )

        assertEquals(setOf("card", "shelf"), removable)
    }

    @Test
    fun `a cycle terminates`() {
        val removable =
            RemovableNodes.select(
                removableIds = emptySet(),
                parents = mapOf("a" to parent("b"), "b" to parent("a")),
            )

        assertEquals(emptySet<String>(), removable)
    }

    @Test
    fun `nothing sponsored removes nothing`() {
        val removable =
            RemovableNodes.select(
                removableIds = emptySet<String>(),
                parents = mapOf("shelf" to parent("card1", "card2")),
            )

        assertEquals(emptySet<String>(), removable)
    }

    @Test
    fun `keeping one shelf spares it and its cards and no ancestor collapses`() {
        val parents =
            mapOf(
                "page" to parent("a", "b"),
                "a" to parent("a1", "a2"),
            )
        val removable = setOf("a", "a1", "a2", "b")

        val kept = RemovableNodes.without(removable, "a", parents)

        assertEquals(setOf("b"), kept)
        assertEquals(setOf("b"), RemovableNodes.select(kept, parents))
    }

    @Test
    fun `an ad below the kept shelf stays removable`() {
        val parents = mapOf("shelf" to parent("card", "ad"))

        val kept =
            RemovableNodes.without(setOf("shelf", "card", "ad"), "shelf", parents) { it != "ad" }

        assertEquals(setOf("ad"), kept)
    }

    @Test
    fun `the node kept is never below another removable node`() {
        val parents = mapOf("shelf" to parent("card"))

        val keep = RemovableNodes.topmost(listOf("card", "shelf"), setOf("shelf", "card"), parents)

        assertEquals("shelf", keep)
    }

    @Test
    fun `a removable shelf with a child that is not removable leaves nothing on the page`() {
        val parents = mapOf("shelf" to parent("card"))

        val survivors = RemovableNodes.survivors(listOf("shelf", "card"), setOf("shelf"), parents)

        assertEquals(emptySet<String>(), survivors)
    }

    @Test
    fun `a kept shelf whose children are all ads is not collapsed again`() {
        val parents = mapOf("shelf" to parent("ad1", "ad2"))

        val kept =
            RemovableNodes.selectKeeping(setOf("shelf", "ad1", "ad2"), "shelf", parents) {
                !it.startsWith("ad")
            }

        assertEquals(setOf("ad1", "ad2"), kept)
    }

    @Test
    fun `the placeholder is a shelf the person filtered before a sponsored one`() {
        val parents = mapOf("ad" to parent("card", paginated = true), "filtered" to parent("app"))

        val placeholder =
            RemovableNodes.placeholder(
                roots = setOf("ad", "filtered"),
                removable = setOf("ad", "filtered"),
                parents = parents,
            ) { it == "filtered" }

        assertEquals("filtered", placeholder)
    }

    @Test
    fun `a sponsored shelf is the placeholder only when it can load more`() {
        val removable = setOf("ad", "card")

        fun placeholder(paginated: Boolean) =
            RemovableNodes.placeholder(
                roots = setOf("ad"),
                removable = removable,
                parents = mapOf("ad" to parent("card", paginated = paginated)),
            ) { false }

        assertEquals("ad", placeholder(paginated = true))
        assertNull(placeholder(paginated = false))
    }
}
