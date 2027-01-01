package eu.hxreborn.gplayadblock.discovery

sealed interface ResolvedTargets {
    data class Suggestion(
        val constructor: ConstructorRef,
        val adInfoField: FieldRef,
    )

    data class Spotlight(
        val tabAccessor: MethodRef,
        val tabDefaultInstanceField: FieldRef,
    )

    data class PageLoader(
        val snapshotConstructor: ConstructorRef,
        val publishSnapshot: MethodRef,
        val loadNext: MethodRef,
    )

    data class Resolved(
        val streamDataMethod: MethodRef,
        val streamDataConstructor: ConstructorRef,
        val streamChildrenField: FieldRef,
        val childHandlersField: FieldRef,
        val childIdField: FieldRef,
        val nodeField: FieldRef,
        val presentationAccessor: MethodRef,
        val presentationKindField: FieldRef,
        val presentationPayloadField: FieldRef,
        val clusterCaseField: FieldRef,
        val clusterPayloadField: FieldRef,
        val clusterServerLogsField: FieldRef,
        val cardKindField: FieldRef,
        val cardPayloadField: FieldRef,
        val cardAdMetadataFields: List<FieldRef>,
        val adPresenceField: FieldRef,
        val responseMethods: List<MethodRef>,
        val responseListFields: List<FieldRef>,
        val nodeWrapperKindField: FieldRef,
        val nodeWrapperPayloadField: FieldRef,
        val nodeIdField: FieldRef,
        val nodePresentationField: FieldRef,
        val nodeChildrenField: FieldRef,
        val rootWrapperKindField: FieldRef,
        val rootWrapperPayloadField: FieldRef,
        val rootChildrenField: FieldRef,
        val childIdsField: FieldRef,
        val childPresenceField: FieldRef,
        val childContinuationField: FieldRef,
        val nodeDefaultInstanceField: FieldRef,
        val rootDefaultInstanceField: FieldRef,
        val cacheAssemblyMethod: MethodRef,
        val cacheNodeChildrenField: FieldRef,
        val cachePageBoundariesField: FieldRef,
        val cachePageBoundariesCopyMethod: MethodRef,
        val childKeyMethod: MethodRef,
        val protobufNewBuilderMethod: MethodRef,
        val protobufMergeMethod: MethodRef,
        val protobufBuildMethod: MethodRef,
        val protobufBuilderMessageField: FieldRef,
        val protobufParseMethod: MethodRef,
        val protobufRegistryFactory: MethodRef,
        val byteStringToByteArrayMethod: MethodRef,
        val protobufToByteArrayMethod: MethodRef,
        val repeatedListCopyMethod: MethodRef,
        val suggestion: Suggestion?,
        val suggestionFailure: String?,
        val spotlight: Spotlight?,
        val spotlightFailure: String?,
        val pageLoader: PageLoader?,
        val pageLoaderFailure: String?,
    ) : ResolvedTargets

    data class Missing(
        val reason: String,
        val retryable: Boolean = false,
    ) : ResolvedTargets

    companion object {
        /** Marks an optional failure caused by an exception during the scan, not a missing target. */
        const val TRANSIENT_FAILURE_MARKER = "resolution threw"
    }
}

/**
 * True when an optional lookup failed with an exception. Such a result is used for this process
 * but not cached, so the next start scans again instead of keeping the filter off.
 */
internal val ResolvedTargets.Resolved.hasTransientFailure: Boolean
    get() =
        listOf(suggestionFailure, spotlightFailure, pageLoaderFailure).any { failure ->
            failure?.contains(ResolvedTargets.TRANSIENT_FAILURE_MARKER) == true
        }
