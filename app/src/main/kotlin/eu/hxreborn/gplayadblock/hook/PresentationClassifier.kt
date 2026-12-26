package eu.hxreborn.gplayadblock.hook

import eu.hxreborn.gplayadblock.discovery.ResolvedTargets
import eu.hxreborn.gplayadblock.hook.ProtoWire.containsSubsequence
import eu.hxreborn.gplayadblock.hook.ProtoWire.lengthDelimitedField
import eu.hxreborn.gplayadblock.hook.ProtoWire.varintField
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

class PresentationClassifier(
    private val presentationKindField: Field,
    private val presentationPayloadField: Field,
    private val clusterCaseField: Field,
    private val clusterPayloadField: Field,
    private val clusterServerLogsField: Field,
    private val byteStringToByteArrayMethod: Method,
    private val protobufToByteArrayMethod: Method,
    private val cardKindField: Field,
    private val cardPayloadField: Field,
    private val cardAdMetadataFields: Map<Class<*>, List<Field>>,
    private val adPresenceField: Field,
) : RemovalPolicy {
    private val cases = Collections.synchronizedMap(WeakHashMap<Any, Int>())

    override fun classify(presentation: Any): Int {
        cases[presentation]?.let { return it }
        val result =
            when (presentationKindField.getInt(presentation)) {
                CLUSTER_PRESENTATION -> clusterCase(presentation)
                CARD_PRESENTATION -> cardCase(presentation)
                else -> 0
            }
        cases[presentation] = result
        return result
    }

    fun isAd(case: Int): Boolean =
        case in AD_CLUSTER_CASES ||
            case == GENERIC_AD_CARD ||
            case == GENERIC_AD_CLUSTER ||
            case == GENERIC_AD_DISCLOSURE_CLUSTER

    override fun isRemovable(case: Int): Boolean = isAd(case)

    override fun caseName(case: Int): String =
        when (case) {
            GENERIC_AD_CARD -> "card:itemAdInfo"
            GENERIC_AD_CLUSTER -> "cluster:adSlot"
            GENERIC_AD_DISCLOSURE_CLUSTER -> "cluster:adDisclosure"
            else -> case.toString()
        }

    private fun clusterCase(presentation: Any): Int {
        val payload = presentationPayloadField.get(presentation)
        if (payload == null || !clusterCaseField.declaringClass.isInstance(payload)) return 0
        val case = clusterCaseField.getInt(payload)
        return when {
            case in AD_CLUSTER_CASES -> {
                case
            }

            hasAdSlotMetadata(payload) -> {
                GENERIC_AD_CLUSTER
            }

            hasAdDisclosureMetadata(case, payload) -> {
                GENERIC_AD_DISCLOSURE_CLUSTER
            }

            else -> {
                case
            }
        }
    }

    private fun hasAdDisclosureMetadata(
        case: Int,
        cluster: Any,
    ): Boolean {
        val headerField = GENERIC_CLUSTER_HEADER_FIELDS[case] ?: return false
        val genericPayload = clusterPayloadField.get(cluster) ?: return false
        val bytes = protobufToByteArrayMethod.invoke(genericPayload) as? ByteArray ?: return false
        val header = lengthDelimitedField(bytes, headerField) ?: return false
        val controls = lengthDelimitedField(header, 7) ?: return false
        val primaryAction = lengthDelimitedField(controls, 14) ?: return false
        val overflow = lengthDelimitedField(primaryAction, 4) ?: return false
        return varintField(overflow, 1) == AD_OVERFLOW_ENUM.toLong() &&
            lengthDelimitedField(primaryAction, 10) != null
    }

    private fun hasAdSlotMetadata(cluster: Any): Boolean {
        val serverLogs = clusterServerLogsField.get(cluster) ?: return false
        val bytes = byteStringToByteArrayMethod.invoke(serverLogs) as? ByteArray ?: return false
        return bytes.containsSubsequence(AD_SLOT_MARKER) ||
            bytes.containsSubsequence(SPONSORED_CLUSTER_MARKER)
    }

    private fun cardCase(presentation: Any): Int {
        val card = presentationPayloadField.get(presentation)
        if (card == null || !cardKindField.declaringClass.isInstance(card)) return 0
        val payload = cardPayloadField.get(card) ?: return 0
        val metadataFields = cardAdMetadataFields[payload.javaClass] ?: return 0
        return if (metadataFields.any { field ->
                val metadata = field.get(payload)
                metadata != null &&
                    adPresenceField.declaringClass.isInstance(metadata) &&
                    adPresenceField.getInt(metadata) and AD_INFO_PRESENT != 0
            }
        ) {
            GENERIC_AD_CARD
        } else {
            0
        }
    }

    companion object {
        fun from(
            classLoader: ClassLoader,
            targets: ResolvedTargets.Resolved,
        ): PresentationClassifier =
            PresentationClassifier(
                presentationKindField = targets.presentationKindField.resolve(classLoader),
                presentationPayloadField = targets.presentationPayloadField.resolve(classLoader),
                clusterCaseField = targets.clusterCaseField.resolve(classLoader),
                clusterPayloadField = targets.clusterPayloadField.resolve(classLoader),
                clusterServerLogsField = targets.clusterServerLogsField.resolve(classLoader),
                byteStringToByteArrayMethod =
                    targets.byteStringToByteArrayMethod.resolve(classLoader),
                protobufToByteArrayMethod = targets.protobufToByteArrayMethod.resolve(classLoader),
                cardKindField = targets.cardKindField.resolve(classLoader),
                cardPayloadField = targets.cardPayloadField.resolve(classLoader),
                cardAdMetadataFields =
                    targets.cardAdMetadataFields
                        .map { field -> field.resolve(classLoader) }
                        .groupBy(Field::getDeclaringClass),
                adPresenceField = targets.adPresenceField.resolve(classLoader),
            )

        val AD_CLUSTER_CASES = setOf(69, 85, 86, 224)
        const val CLUSTER_PRESENTATION = 1
        const val CARD_PRESENTATION = 2
        val GENERIC_CLUSTER_HEADER_FIELDS = mapOf(2 to 6, 34 to 1)
        const val AD_INFO_PRESENT = 2
        const val GENERIC_AD_CARD = -1
        const val GENERIC_AD_CLUSTER = -2
        const val GENERIC_AD_DISCLOSURE_CLUSTER = -3
        const val AD_OVERFLOW_ENUM = 3
        val AD_SLOT_MARKER = "ads_slot_".toByteArray(Charsets.US_ASCII)
        val SPONSORED_CLUSTER_MARKER = "sponsored_cluster".toByteArray(Charsets.US_ASCII)
    }
}
