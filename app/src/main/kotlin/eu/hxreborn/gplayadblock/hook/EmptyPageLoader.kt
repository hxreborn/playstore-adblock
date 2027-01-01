package eu.hxreborn.gplayadblock.hook

import android.os.Handler
import android.os.Looper
import eu.hxreborn.gplayadblock.Logger
import eu.hxreborn.gplayadblock.discovery.ResolvedTargets
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

/**
 * Asks Play Store for the next page when the filters leave a page without a single shelf.
 *
 * Play Store requests a page when a shelf near the end of the list appears on screen. With no shelf
 * at all nothing asks, and the tab says "No results found" although the stream has more pages. The
 * stream publishes a snapshot for every state, so an empty one with more pages is the signal.
 */
internal object EmptyPageLoader {
    private val requests = EmptyPageRequests(MAX_REQUESTS, PLACEHOLDER_REQUESTS)

    // Installed, and no stream of another implementation was seen. What happens to a single stream
    // is in [requests].
    @Volatile
    private var available = false

    /**
     * While false, the filters leave a placeholder shelf on a page they would empty. They run in
     * Play Store's page store, before a stream has the page, so one answer has to do for every
     * stream. A stream in trouble brings the placeholder back for all, which is always safe.
     */
    val active: Boolean
        get() = available && !requests.isRunningOut()

    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        targets: ResolvedTargets.PageLoader,
    ) {
        val snapshotConstructor = targets.snapshotConstructor.resolve(classLoader)
        val publishSnapshot = targets.publishSnapshot.resolve(classLoader)
        val rootClass = publishSnapshot.declaringClass
        val loadNext = targets.loadNext.resolve(classLoader)
        val types = snapshotConstructor.parameterTypes
        val streamIndex =
            types.indices.single { index ->
                types[index] != Any::class.java && types[index].isAssignableFrom(rootClass)
            }
        val childrenIndex = types.indices.single { types[it] == List::class.java }
        val hasMoreIndex = childrenIndex + 1
        require(types.getOrNull(hasMoreIndex) == Boolean::class.javaPrimitiveType) {
            "snapshot has no more-pages flag after its children"
        }
        val errorIndex = types.indices.single { types[it] == Throwable::class.java }
        require(loadNext.declaringClass.isAssignableFrom(rootClass))
        loadNext.isAccessible = true
        val lastSnapshotField =
            loadNext.declaringClass.declaredFields
                .singleOrNull { it.type == snapshotConstructor.declaringClass }
                ?.also { it.isAccessible = true }
        val currentPublication = ThreadLocal<Publication>()
        val handler = Handler(Looper.getMainLooper())
        module
            .hook(snapshotConstructor)
            .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH)
            .intercept { chain ->
                val result = chain.proceed()
                var publishHeld: Runnable? = null
                try {
                    val stream = chain.getArg(streamIndex)
                    val children = chain.getArg(childrenIndex) as? List<*>
                    if (available && stream != null && children != null) {
                        val hasMore = chain.getArg(hasMoreIndex) == true
                        val failed = chain.getArg(errorIndex) != null
                        val attempt = requests.next(stream, children.size, hasMore, failed)
                        if (attempt != null) {
                            val delay = if (failed) retryDelayMillis(attempt) else 0L
                            val publication = currentPublication.get()
                            if (!failed && publication?.stream === stream) {
                                publishHeld =
                                    Runnable {
                                        publishSnapshot.invoke(stream, publication.loadState)
                                    }
                            }
                            request(handler, loadNext, stream, attempt, delay, publishHeld)
                        }
                    }
                } catch (exception: Exception) {
                    publishHeld = null
                    Logger.error("empty page check failed", exception)
                }
                if (publishHeld != null) throw HeldSnapshot(chain.thisObject)
                result
            }
        if (lastSnapshotField != null) {
            holdEmptySnapshots(module, publishSnapshot, lastSnapshotField, currentPublication)
        } else {
            Logger.warn("empty page: last snapshot field not found, cannot hold empty pages")
        }
        available = true
    }

    private fun holdEmptySnapshots(
        module: XposedModule,
        publishSnapshot: Method,
        lastSnapshotField: Field,
        currentPublication: ThreadLocal<Publication>,
    ) {
        module
            .hook(publishSnapshot)
            .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH)
            .intercept { chain ->
                val outer = currentPublication.get()
                currentPublication.set(Publication(chain.thisObject, chain.getArg(0)))
                try {
                    chain.proceed()
                } catch (held: HeldSnapshot) {
                    lastSnapshotField.set(chain.thisObject, held.snapshot)
                    null
                } finally {
                    currentPublication.set(outer)
                }
            }
    }

    private fun request(
        handler: Handler,
        loadNext: Method,
        stream: Any,
        attempt: Int,
        delay: Long,
        publishHeld: Runnable?,
    ) {
        if (!loadNext.declaringClass.isInstance(stream)) {
            // Another stream implementation: go back to keeping a placeholder shelf.
            available = false
            Logger.warn("empty page: ${stream.javaClass.name} cannot be asked for the next page")
            return
        }
        // Posted, because the stream is still publishing this snapshot.
        val load =
            Runnable {
                if (!requests.started(stream)) return@Runnable
                if (available && askForNextPage(loadNext, stream, attempt)) return@Runnable
                // This page is left empty, but the next load keeps a placeholder shelf.
                requests.giveUp(stream)
                publish(publishHeld)
            }
        handler.postDelayed(load, delay)
    }

    private fun askForNextPage(
        loadNext: Method,
        stream: Any,
        attempt: Int,
    ): Boolean =
        try {
            loadNext.invoke(stream)
            Logger.debug { "empty page: asked for the next page, attempt $attempt" }
            true
        } catch (exception: Exception) {
            Logger.error("empty page: asking for the next page failed", exception)
            false
        }

    private fun publish(heldSnapshot: Runnable?) {
        try {
            heldSnapshot?.run()
        } catch (exception: Exception) {
            Logger.error("empty page: publishing the held snapshot failed", exception)
        }
    }

    private class Publication(
        val stream: Any?,
        val loadState: Any?,
    )

    private class HeldSnapshot(
        val snapshot: Any?,
    ) : RuntimeException(null, null, false, false)

    internal fun retryDelayMillis(attempt: Int): Long =
        (FIRST_RETRY_MILLIS shl (attempt - 2).coerceIn(0, MAX_RETRY_DOUBLINGS))
            .coerceAtMost(MAX_RETRY_MILLIS)

    private const val MAX_REQUESTS = 10
    private const val PLACEHOLDER_REQUESTS = 3
    private const val FIRST_RETRY_MILLIS = 2_000L
    private const val MAX_RETRY_MILLIS = 30_000L
    private const val MAX_RETRY_DOUBLINGS = 4
}

/**
 * Counts the pages requested in a row for each stream, so a stream that stays empty stops at
 * [limit]. The last [placeholderRequests] are made with the placeholder shelf back on, so the page
 * they bring has a shelf that lets Play Store go on by itself.
 */
internal class EmptyPageRequests(
    private val limit: Int,
    private val placeholderRequests: Int,
) {
    private val counts = WeakHashMap<Any, Int>()
    private val queued = Collections.newSetFromMap(WeakHashMap<Any, Boolean>())

    /** The number of this request, or null when the snapshot needs none or one is queued. */
    @Synchronized
    fun next(
        stream: Any,
        childCount: Int,
        hasMore: Boolean,
        failed: Boolean,
    ): Int? {
        if (childCount > 0 || !hasMore) {
            queued.remove(stream)
            if (childCount > 0 || !failed) counts.remove(stream)
            return null
        }
        if (stream in queued) return null
        val attempt = (counts[stream] ?: 0) + 1
        if (attempt > limit) return null
        counts[stream] = attempt
        queued.add(stream)
        return attempt
    }

    /**
     * The queued request is about to run, so the next empty snapshot may ask again. False when the
     * stream got shelves or reached its end while the request waited.
     */
    @Synchronized
    fun started(stream: Any): Boolean = queued.remove(stream)

    /** Makes no more requests for [stream] until a shelf arrives, as if it had reached [limit]. */
    @Synchronized
    fun giveUp(stream: Any) {
        counts[stream] = limit
    }

    /** Whether a stream is on its last requests. */
    @Synchronized
    fun isRunningOut(): Boolean = counts.values.any { it > limit - placeholderRequests }
}
