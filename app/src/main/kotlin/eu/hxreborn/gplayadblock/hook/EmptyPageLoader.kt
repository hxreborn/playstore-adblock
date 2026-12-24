package eu.hxreborn.gplayadblock.hook

import android.os.Handler
import android.os.Looper
import eu.hxreborn.gplayadblock.Logger
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * Asks Play Store for the next page when the filters leave a page without a single shelf.
 *
 * Play Store requests a page when a shelf near the end of the list appears on screen. With no shelf
 * at all nothing asks, and the tab says "No results found" although the stream has more pages. The
 * stream publishes a snapshot for every state, so an empty one with more pages is the signal.
 */
internal object EmptyPageLoader {
    /** True once installed: the filters no longer have to leave a placeholder shelf. */
    @Volatile
    var active = false
        private set

    fun install(
        module: XposedModule,
        snapshotConstructor: Constructor<*>,
        rootClass: Class<*>,
        loadNext: Method,
    ) {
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
        val handler = Handler(Looper.getMainLooper())
        val requests = EmptyPageRequests(MAX_REQUESTS)
        module
            .hook(snapshotConstructor)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val result = chain.proceed()
                try {
                    val stream = chain.getArg(streamIndex)
                    val children = chain.getArg(childrenIndex) as? List<*>
                    if (stream != null && children != null) {
                        val hasMore = chain.getArg(hasMoreIndex) == true
                        val failed = chain.getArg(errorIndex) != null
                        val attempt = requests.next(stream, children.size, hasMore, failed)
                        if (attempt != null) request(handler, loadNext, stream, attempt)
                    }
                } catch (exception: Exception) {
                    Logger.error("empty page check failed", exception)
                }
                result
            }
        active = true
    }

    private fun request(
        handler: Handler,
        loadNext: Method,
        stream: Any,
        attempt: Int,
    ) {
        if (!loadNext.declaringClass.isInstance(stream)) {
            // Another stream implementation: go back to keeping a placeholder shelf.
            active = false
            Logger.warn("empty page: ${stream.javaClass.name} cannot be asked for the next page")
            return
        }
        // Posted, because the stream is still publishing this snapshot.
        handler.post {
            try {
                loadNext.invoke(stream)
                Logger.debug { "empty page: asked for the next page, attempt $attempt" }
            } catch (exception: Exception) {
                Logger.error("empty page: asking for the next page failed", exception)
            }
        }
    }

    private const val MAX_REQUESTS = 10
}

/** Counts the pages requested in a row for each stream, so a stream that stays empty stops. */
internal class EmptyPageRequests(
    private val limit: Int,
) {
    private val counts = WeakHashMap<Any, Int>()

    /** The number of this request, or null when the snapshot needs none. */
    @Synchronized
    fun next(
        stream: Any,
        childCount: Int,
        hasMore: Boolean,
        failed: Boolean,
    ): Int? {
        if (childCount > 0) {
            counts.remove(stream)
            return null
        }
        if (!hasMore || failed) return null
        val attempt = (counts[stream] ?: 0) + 1
        if (attempt > limit) return null
        counts[stream] = attempt
        return attempt
    }
}
