package eu.hxreborn.gplayadblock.hook

internal object RemovableNodes {
    data class Parent<T>(
        val childIds: List<T>,
        val paginated: Boolean,
    )

    /** [removable] without [keep] and everything below it, so one node stays on the page. */
    fun <T> without(
        removable: Set<T>,
        keep: T,
        parents: Map<T, Parent<T>>,
    ): Set<T> {
        val result = HashSet(removable)
        val visited = HashSet<T>()
        val pending = ArrayDeque(listOf(keep))
        while (pending.isNotEmpty()) {
            val id = pending.removeLast()
            if (!visited.add(id)) continue
            result.remove(id)
            parents[id]?.childIds?.let(pending::addAll)
        }
        return result
    }

    fun <T> select(
        removableIds: Set<T>,
        parents: Map<T, Parent<T>>,
    ): Set<T> {
        val removable = HashSet(removableIds)
        var changed = true
        while (changed) {
            changed = false
            for ((id, parent) in parents) {
                if (id in removable || parent.paginated || parent.childIds.isEmpty()) continue
                if (parent.childIds.all(removable::contains)) {
                    removable += id
                    changed = true
                }
            }
        }
        return removable
    }
}
