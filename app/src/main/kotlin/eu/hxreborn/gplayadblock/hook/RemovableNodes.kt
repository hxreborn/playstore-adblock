package eu.hxreborn.gplayadblock.hook

internal object RemovableNodes {
    data class Parent<T>(
        val childIds: List<T>,
        val paginated: Boolean,
    )

    /**
     * [removable] without [keep] and the nodes below it that [exempt] spares, so one shelf stays
     * on the page. Anything below [keep] that [exempt] rejects, such as an ad, stays removable.
     */
    fun <T> without(
        removable: Set<T>,
        keep: T,
        parents: Map<T, Parent<T>>,
        exempt: (T) -> Boolean = { true },
    ): Set<T> {
        val result = HashSet(removable)
        result.remove(keep)
        for (id in descendants(listOf(keep), parents)) {
            if (exempt(id)) result.remove(id)
        }
        return result
    }

    /**
     * What stays removable once [keep] is spared: [without], then [select] for the rest, but never
     * [keep] itself, so a shelf whose loaded children are all ads is not collapsed back out.
     */
    fun <T> selectKeeping(
        removable: Set<T>,
        keep: T,
        parents: Map<T, Parent<T>>,
        exempt: (T) -> Boolean = { true },
    ): Set<T> = select(without(removable, keep, parents, exempt), parents) - keep

    /** The first of [candidates] that is not below any removable node, so nothing hides it. */
    fun <T> topmost(
        candidates: List<T>,
        removable: Set<T>,
        parents: Map<T, Parent<T>>,
    ): T? {
        val hidden = descendants(removable, parents)
        return candidates.firstOrNull { it !in hidden }
    }

    fun <T> placeholder(
        roots: Set<T>,
        removable: Set<T>,
        parents: Map<T, Parent<T>>,
        isUserFilter: (T) -> Boolean,
    ): T? {
        val removableRoots = removable.filter(roots::contains)
        return topmost(removableRoots.filter(isUserFilter), removable, parents)
            ?: topmost(removableRoots.filter { parents[it]?.paginated == true }, removable, parents)
    }

    /** The ids of [all] that stay on the page: not removable and not below a removable node. */
    fun <T> survivors(
        all: Collection<T>,
        removable: Set<T>,
        parents: Map<T, Parent<T>>,
    ): Set<T> = all.toSet() - removable - descendants(removable, parents)

    private fun <T> descendants(
        roots: Collection<T>,
        parents: Map<T, Parent<T>>,
    ): Set<T> {
        val seen = HashSet<T>()
        val pending = ArrayDeque<T>()
        roots.forEach { root -> parents[root]?.childIds?.let(pending::addAll) }
        while (pending.isNotEmpty()) {
            val id = pending.removeLast()
            if (!seen.add(id)) continue
            parents[id]?.childIds?.let(pending::addAll)
        }
        return seen
    }

    fun <T> emptiedShelves(
        rootChildIds: Collection<T>,
        loadedIds: Set<T>,
        removable: Set<T>,
        parents: Map<T, Parent<T>>,
        removesShelf: (T) -> Boolean,
    ): Set<T> {
        if (removable.none(removesShelf)) return emptySet()
        val referenced = parents.values.flatMapTo(HashSet(rootChildIds)) { it.childIds }
        return parents
            .filter { (id, parent) ->
                val loaded = parent.childIds.filter(loadedIds::contains)
                parent.paginated &&
                    id in referenced &&
                    loaded.all(removable::contains) &&
                    loaded.any(removesShelf)
            }.keys
    }

    fun <T> selectWithEmptiedShelves(
        rootChildIds: Collection<T>,
        loadedIds: Set<T>,
        removable: Set<T>,
        parents: Map<T, Parent<T>>,
        removesShelf: (T) -> Boolean,
    ): Set<T> =
        select(
            removable + emptiedShelves(rootChildIds, loadedIds, removable, parents, removesShelf),
            parents,
        )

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
