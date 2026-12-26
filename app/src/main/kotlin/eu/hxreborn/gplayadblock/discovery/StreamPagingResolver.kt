package eu.hxreborn.gplayadblock.discovery

import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Modifier

internal class ResolutionFailure(
    reason: String,
) : RuntimeException(reason)

internal object StreamPagingResolver {
    private const val SNAPSHOT_ANCHOR = "Snapshot{%s,%s,%s,%s}"
    private const val LOAD_NEXT_ANCHOR = "StreamDataStore is not initialized."
    private val nonKeyTypes =
        setOf(
            "boolean",
            "byte",
            "char",
            "double",
            "float",
            "int",
            "long",
            "short",
            "java.util.List",
            "java.lang.Throwable",
            "java.lang.String",
        )

    fun snapshotConstructor(bridge: DexKitBridge): MethodData {
        val snapshots =
            bridge
                .findMethod {
                    matcher { usingStrings(SNAPSHOT_ANCHOR) }
                }.filter {
                    it.returnTypeName == "java.lang.String" &&
                        !Modifier.isStatic(it.modifiers)
                }
        val snapshot =
            snapshots.singleOrNull()
                ?: throw ResolutionFailure("stream snapshot methods=${snapshots.size}")
        val constructors =
            snapshot.declaredClass?.methods.orEmpty().filter { method ->
                method.isConstructor && hasSnapshotKeyFirst(method.paramTypeNames)
            }
        return constructors.singleOrNull()
            ?: throw ResolutionFailure("stream snapshot constructors=${constructors.size}")
    }

    fun rootPublisher(snapshotConstructor: MethodData): MethodData {
        val publishers =
            snapshotConstructor.callers.filter { method ->
                !Modifier.isStatic(method.modifiers) && method.returnTypeName == "void" &&
                    method.paramCount == 1 &&
                    method.declaredClassName != snapshotConstructor.declaredClassName
            }
        return publishers.singleOrNull()
            ?: throw ResolutionFailure("stream root callers=${publishers.size}")
    }

    fun loadNext(bridge: DexKitBridge): MethodData {
        val loadMethods =
            bridge
                .findMethod {
                    matcher { usingStrings(LOAD_NEXT_ANCHOR) }
                }.filter {
                    !Modifier.isStatic(it.modifiers) && it.paramCount == 0 &&
                        it.returnTypeName == "void"
                }
        return loadMethods.singleOrNull()
            ?: throw ResolutionFailure("stream load methods=${loadMethods.size}")
    }

    internal fun hasSnapshotKeyFirst(types: List<String>): Boolean =
        types.firstOrNull()?.let {
            it !in nonKeyTypes &&
                types.count { type -> type == "java.util.List" } == 1 &&
                "boolean" in types && "java.lang.Throwable" in types
        } == true
}
