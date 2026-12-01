package eu.hxreborn.gplayadblock.hook

interface RemovalPolicy {
    fun classify(presentation: Any): Int

    fun isRemovable(case: Int): Boolean

    fun caseName(case: Int): String

    // Cases that come from the person's own filter switches, as opposed to ads.
    fun isUserFilter(case: Int): Boolean = false

    // Cases that match a card whose whole shelf the person wants gone.
    fun isShelfCard(case: Int): Boolean = false

    // Shelves keep a continuation token, so they never collapse once emptied unless this is on.
    val collapsesPaginatedParents: Boolean get() = false

    fun orderingContext(parent: Any): Any? = null

    fun strippedPresentation(
        presentation: Any,
        editor: ProtoEditor,
    ): Any? = null

    fun orderedChildren(
        context: Any,
        nodeId: Any,
        presentation: Any?,
        childIds: List<Any>,
        nodeFor: (Any) -> Any?,
        childNodesFor: (Any) -> List<Any?> = { emptyList() },
    ): List<Any>? = null
}
