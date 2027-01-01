package eu.hxreborn.gplayadblock.full

import eu.hxreborn.gplayadblock.discovery.FieldRef
import eu.hxreborn.gplayadblock.discovery.MethodRef
import eu.hxreborn.gplayadblock.discovery.SampleTargets
import eu.hxreborn.gplayadblock.hook.PresentationClassifier
import eu.hxreborn.gplayadblock.hook.PresentationClassifierTest.AdMetadata
import eu.hxreborn.gplayadblock.hook.PresentationClassifierTest.AppCard
import eu.hxreborn.gplayadblock.hook.PresentationClassifierTest.ByteString
import eu.hxreborn.gplayadblock.hook.PresentationClassifierTest.Card
import eu.hxreborn.gplayadblock.hook.PresentationClassifierTest.Cluster
import eu.hxreborn.gplayadblock.hook.PresentationClassifierTest.GenericPayload
import eu.hxreborn.gplayadblock.hook.PresentationClassifierTest.Presentation
import eu.hxreborn.gplayadblock.hook.ProtoEditor
import eu.hxreborn.gplayadblock.settings.prefs.FilterCategory
import eu.hxreborn.gplayadblock.settings.prefs.FilterSettings
import eu.hxreborn.gplayadblock.settings.prefs.FilterSwitch
import eu.hxreborn.gplayadblock.settings.prefs.ShelfMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Field

class FullRemovalPolicyTest {
    private val sponsored =
        PresentationClassifier(
            presentationKindField = field<Presentation>("kind"),
            presentationPayloadField = field<Presentation>("payload"),
            clusterCaseField = field<Cluster>("case"),
            clusterPayloadField = field<Cluster>("payload"),
            clusterServerLogsField = field<Cluster>("serverLogs"),
            byteStringToByteArrayMethod = ByteString::class.java.getDeclaredMethod("toByteArray"),
            protobufToByteArrayMethod = GenericPayload::class.java.getDeclaredMethod("toByteArray"),
            cardKindField = field<Card>("kind"),
            cardPayloadField = field<Card>("payload"),
            cardAdMetadataFields =
                mapOf(
                    AppCard::class.java to listOf(field<AppCard>("itemAdInfo")),
                ),
            adPresenceField = field<AdMetadata>("bitField"),
        )

    private fun policy(
        hideLiveOps: Boolean = false,
        hidePreRegistrationGames: Boolean = false,
        hideSearchPromotions: Boolean = false,
        shelfClusters: Set<Int> = emptySet(),
        shelfMarkers: Set<String> = emptySet(),
    ) = FullRemovalPolicy(
        sponsored = sponsored,
        presentationKindField = field<Presentation>("kind"),
        presentationPayloadField = field<Presentation>("payload"),
        clusterCaseField = field<Cluster>("case"),
        clusterServerLogsField = field<Cluster>("serverLogs"),
        byteStringToByteArrayMethod = ByteString::class.java.getDeclaredMethod("toByteArray"),
        cardKindField = field<Card>("kind"),
        cardPayloadField = field<Card>("payload"),
        protobufToByteArrayMethod = GenericPayload::class.java.getDeclaredMethod("toByteArray"),
        hideLiveOps = hideLiveOps,
        hidePreRegistrationGames = hidePreRegistrationGames,
        hideSearchPromotions = hideSearchPromotions,
        shelfClusters = shelfClusters,
        shelfMarkers = shelfMarkers,
    )

    private val everyFilterOn =
        policy(hideLiveOps = true, hidePreRegistrationGames = true, hideSearchPromotions = true)

    @Test
    fun `with every content filter off it removes what the sponsored classifier removes`() {
        val off = policy()
        val samples =
            listOf(
                cluster(69),
                cluster(109),
                cluster(2, serverLogs = "searchpage_ads_slot_1_mdp"),
                cluster(2, serverLogs = "promotion_3000000d51_pre_registration_games"),
                cluster(67, serverLogs = "search_quality_cluster_COLLAPSED_DEV_SUCCESS_CLUSTER_0"),
                card(AppCard(itemAdInfo = null), kind = LIVE_OPS_CARD_KIND),
                card(AppCard(AdMetadata(bitField = ITEM_AD_INFO_BIT)), kind = 1),
            )
        for (presentation in samples) {
            assertEquals(
                sponsored.isRemovable(sponsored.classify(presentation)),
                off.isRemovable(off.classify(presentation)),
            )
        }
    }

    @Test
    fun `an optional check that throws leaves the sponsored result in place`() {
        val reported = ArrayList<Exception>()
        val failing =
            FullRemovalPolicy(
                sponsored = sponsored,
                presentationKindField = field<Presentation>("kind"),
                presentationPayloadField = field<Presentation>("payload"),
                clusterCaseField = field<Cluster>("case"),
                clusterServerLogsField = field<Cluster>("serverLogs"),
                byteStringToByteArrayMethod = String::class.java.getDeclaredMethod("getBytes"),
                cardKindField = field<Card>("kind"),
                cardPayloadField = field<Card>("payload"),
                protobufToByteArrayMethod =
                    GenericPayload::class.java.getDeclaredMethod("toByteArray"),
                hideLiveOps = true,
                hidePreRegistrationGames = true,
                hideSearchPromotions = true,
                reportFailure = reported::add,
            )
        val sponsoredShelf = cluster(69)
        val markedShelf = cluster(2, serverLogs = "promotion_3000000d51_pre_registration_games")

        assertTrue(failing.isRemovable(failing.classify(sponsoredShelf)))
        assertFalse(failing.isRemovable(failing.classify(markedShelf)))
        assertEquals(1, reported.size)
    }

    @Test
    fun `a card without embedded LiveOps details keeps its presentation`() {
        val unusedEditor =
            ProtoEditor(
                newBuilderMethod = Any::class.java.getDeclaredMethod("toString"),
                mergeMethod = Any::class.java.getDeclaredMethod("toString"),
                buildMethod = Any::class.java.getDeclaredMethod("toString"),
                builderMessageField = field<Card>("payload"),
                parseMethod = Any::class.java.getDeclaredMethod("toString"),
                registry = Any(),
                toByteArrayMethod = Any::class.java.getDeclaredMethod("toString"),
                repeatedListCopyMethod = Any::class.java.getDeclaredMethod("toString"),
            )
        val presentation = card(GenericPayload(byteArrayOf(0x08, 0x01)), kind = 1)
        assertNull(policy().strippedPresentation(presentation, unusedEditor))
        assertNull(everyFilterOn.strippedPresentation(presentation, unusedEditor))
    }

    @Test
    fun `a sponsored editorial card stays sponsored with editorial filtering on and off`() {
        val presentation =
            card(AppCard(AdMetadata(bitField = ITEM_AD_INFO_BIT)), kind = LIVE_OPS_CARD_KIND)
        for (candidate in listOf(policy(), everyFilterOn)) {
            assertEquals(PresentationClassifier.GENERIC_AD_CARD, candidate.classify(presentation))
            assertTrue(candidate.isRemovable(candidate.classify(presentation)))
        }
    }

    @Test
    fun `an unsponsored editorial card is removed only when its filter is on`() {
        val presentation = card(AppCard(itemAdInfo = null), kind = LIVE_OPS_CARD_KIND)
        assertFalse(policy().isRemovable(policy().classify(presentation)))
        val on = policy(hideLiveOps = true)
        assertEquals(FullRemovalPolicy.EDITORIAL_PROMOTION_CARD, on.classify(presentation))
        assertTrue(on.isRemovable(on.classify(presentation)))
    }

    @Test
    fun `a promotion card of another kind is recognised by its editorial page link`() {
        val link = "browseEditorialContentPage?id=apps_mc_games_apps_cmp_bestof2026_xfn_hub_fcp"
        val promotion = card(GenericPayload(link.toByteArray()), kind = 26)
        val plainApp = card(GenericPayload("details?doc=com.truecaller".toByteArray()), kind = 18)
        assertFalse(policy().isRemovable(policy().classify(promotion)))
        val on = policy(hideLiveOps = true)
        assertEquals(FullRemovalPolicy.EDITORIAL_PROMOTION_CARD, on.classify(promotion))
        assertFalse(on.isRemovable(on.classify(plainApp)))
    }

    @Test
    fun `only an editorial card removes the shelf it leaves empty`() {
        val on = everyFilterOn
        val editorial = card(AppCard(itemAdInfo = null), kind = LIVE_OPS_CARD_KIND)
        val ad = card(AppCard(AdMetadata(bitField = ITEM_AD_INFO_BIT)), kind = 1)
        assertTrue(on.removesEmptiedShelf(on.classify(editorial)))
        assertFalse(on.removesEmptiedShelf(on.classify(ad)))
        assertFalse(policy().removesEmptiedShelf(policy().classify(editorial)))
    }

    @Test
    fun `a pre-registration shelf is removed only when its filter is on`() {
        val presentation = cluster(2, serverLogs = "promotion_3000000d51_pre_registration_games")
        val searchOnly = policy(hideSearchPromotions = true)
        assertFalse(searchOnly.isRemovable(searchOnly.classify(presentation)))
        val on = policy(hidePreRegistrationGames = true)
        assertEquals(FullRemovalPolicy.PRE_REGISTRATION_GAMES_CLUSTER, on.classify(presentation))
    }

    @Test
    fun `a promoted search shelf is removed only when its filter is on`() {
        val presentation =
            cluster(67, serverLogs = "search_quality_cluster_COLLAPSED_DEV_SUCCESS_CLUSTER_0")
        assertFalse(policy().isRemovable(policy().classify(presentation)))
        val on = policy(hideSearchPromotions = true)
        assertEquals(FullRemovalPolicy.SEARCH_PROMOTION_CLUSTER, on.classify(presentation))
    }

    @Test
    fun `each content switch removes its own content and nothing else`() {
        val samples =
            mapOf(
                FilterSwitch.HIDE_PRE_REGISTRATION_GAMES to
                    cluster(2, serverLogs = "promotion_3000000d51_pre_registration_games"),
                FilterSwitch.HIDE_SEARCH_PROMOTIONS to
                    cluster(
                        67,
                        serverLogs = "search_quality_cluster_COLLAPSED_DEV_SUCCESS_CLUSTER_0",
                    ),
                FilterSwitch.HIDE_SHORTS_AND_DRAMAS to cluster(SHORTS_AND_DRAMAS_CLUSTER),
                FilterSwitch.HIDE_DEVICE_DEALS to
                    cluster(MULTI_CONTENT_CLUSTER, serverLogs = DEVICE_DEALS_MARKER),
                FilterSwitch.HIDE_WEBCOMIC_PREVIEWS to
                    cluster(MULTI_CONTENT_CLUSTER, serverLogs = "COMIC_PRE_READ_WEBTOON"),
                FilterSwitch.HIDE_MANGA_PREVIEWS to
                    cluster(
                        37,
                        serverLogs = "COMIC_PRE_READ_MANGA",
                    ),
                FilterSwitch.HIDE_MOVIES_AND_TV to
                    cluster(106, serverLogs = "media_and_entertainment_engagement_content_cluster"),
                FilterSwitch.HIDE_SPORTS_SHELVES to
                    cluster(164, serverLogs = "apps_sports_cluster_/m/05jvx"),
                FilterSwitch.HIDE_CONTENT_FROM_APPS to cluster(145),
            )
        val contentSwitches =
            FilterSwitch.entries.filter { it.category == FilterCategory.CONTENT } -
                setOf(FilterSwitch.HIDE_LIVE_OPS, FilterSwitch.SORT_SEARCH_RESULTS)
        assertEquals(contentSwitches.toSet(), samples.keys)
        for (switch in contentSwitches) {
            val policy =
                FullRemovalPolicy.from(
                    sponsored,
                    javaClass.classLoader!!,
                    targets,
                    FilterSettings(enabled = setOf(switch)),
                )
            val removed = samples.filterValues { policy.isRemovable(policy.classify(it)) }.keys
            assertEquals(setOf(switch), removed)
        }
    }

    @Test
    fun `a shorts and dramas shelf is removed only when its filter is on`() {
        val presentation = cluster(SHORTS_AND_DRAMAS_CLUSTER)
        assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
        val on = policy(shelfClusters = setOf(SHORTS_AND_DRAMAS_CLUSTER))
        val case = on.classify(presentation)
        assertTrue(on.isRemovable(case))
        assertTrue(on.isUserFilter(case))
        assertEquals("shelf:cluster216", on.caseName(case))
        assertFalse(on.isRemovable(on.classify(cluster(2))))
    }

    @Test
    fun `a sponsored shelf of the filtered cluster type stays an ad`() {
        val presentation = cluster(SHORTS_AND_DRAMAS_CLUSTER, serverLogs = "apps_ads_slot_1")
        val on = policy(shelfClusters = setOf(SHORTS_AND_DRAMAS_CLUSTER))
        val case = on.classify(presentation)
        assertEquals(PresentationClassifier.GENERIC_AD_CLUSTER, case)
        assertFalse(on.isUserFilter(case))
    }

    @Test
    fun `a device deals shelf is removed only when its filter is on`() {
        val presentation = cluster(MULTI_CONTENT_CLUSTER, serverLogs = DEVICE_DEALS_MARKER)
        assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
        val on = policy(shelfMarkers = setOf(DEVICE_DEALS_MARKER))
        val case = on.classify(presentation)
        assertTrue(on.isRemovable(case))
        assertTrue(on.isUserFilter(case))
        assertEquals("shelf:log:$DEVICE_DEALS_MARKER", on.caseName(case))
    }

    @Test
    fun `the device deals switch covers the shelf the home page serves per campaign`() {
        val shelf = FilterSwitch.HIDE_DEVICE_DEALS.shelf as ShelfMatch.ServerLog
        val on = policy(shelfMarkers = shelf.markers)
        val served =
            listOf(
                cluster(MULTI_CONTENT_CLUSTER, serverLogs = "hardware_shop_deals_cluster"),
                cluster(MULTI_CONTENT_CLUSTER, serverLogs = "hardware_shop_cluster_google_fi"),
                cluster(18, serverLogs = "hardware_shop_cluster_seasonal"),
            )
        for (presentation in served) {
            assertTrue(on.isRemovable(on.classify(presentation)))
        }
    }

    @Test
    fun `the webcomic previews switch removes its shelf and leaves the others`() {
        val shelf = FilterSwitch.HIDE_WEBCOMIC_PREVIEWS.shelf as ShelfMatch.ServerLog
        val on = policy(shelfMarkers = shelf.markers)
        val own = listOf("COMIC_PRE_READ_WEBTOON")
        val others = listOf("COMIC_PRE_READ_MANGA", "recommended_for_you_APPLICATION")
        for (tag in own) {
            val presentation = cluster(MULTI_CONTENT_CLUSTER, serverLogs = tag)
            assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
            val case = on.classify(presentation)
            assertTrue(on.isRemovable(case))
            assertTrue(on.isUserFilter(case))
        }
        for (tag in others) {
            val presentation = cluster(MULTI_CONTENT_CLUSTER, serverLogs = tag)
            assertFalse(on.isRemovable(on.classify(presentation)))
        }
    }

    @Test
    fun `the manga previews switch removes its shelf and leaves the others`() {
        val shelf = FilterSwitch.HIDE_MANGA_PREVIEWS.shelf as ShelfMatch.ServerLog
        val on = policy(shelfMarkers = shelf.markers)
        val own = listOf("COMIC_PRE_READ_MANGA")
        val others = listOf("COMIC_PRE_READ_WEBTOON", "recommended_for_you_APPLICATION")
        for (tag in own) {
            val presentation = cluster(MULTI_CONTENT_CLUSTER, serverLogs = tag)
            assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
            val case = on.classify(presentation)
            assertTrue(on.isRemovable(case))
            assertTrue(on.isUserFilter(case))
        }
        for (tag in others) {
            val presentation = cluster(MULTI_CONTENT_CLUSTER, serverLogs = tag)
            assertFalse(on.isRemovable(on.classify(presentation)))
        }
    }

    @Test
    fun `the movies and TV picks switch removes its shelf and leaves the others`() {
        val shelf = FilterSwitch.HIDE_MOVIES_AND_TV.shelf as ShelfMatch.ServerLog
        val on = policy(shelfMarkers = shelf.markers)
        val presentation =
            cluster(106, serverLogs = "media_and_entertainment_engagement_content_cluster")
        assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
        val case = on.classify(presentation)
        assertTrue(on.isRemovable(case))
        assertTrue(on.isUserFilter(case))
        for (tag in listOf("apps_sports_cluster_/m/05jvx", "recommended_for_you_APPLICATION")) {
            assertFalse(on.isRemovable(on.classify(cluster(106, serverLogs = tag))))
        }
    }

    @Test
    fun `the sports shelves switch removes its shelf and leaves the others`() {
        val shelf = FilterSwitch.HIDE_SPORTS_SHELVES.shelf as ShelfMatch.ServerLog
        val on = policy(shelfMarkers = shelf.markers)
        val presentation = cluster(164, serverLogs = "apps_sports_cluster_/m/05jvx")
        assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
        val case = on.classify(presentation)
        assertTrue(on.isRemovable(case))
        assertTrue(on.isUserFilter(case))
        for (tag in listOf(
            "media_and_entertainment_engagement_content_cluster",
            "recommended_for_you_APPLICATION",
        )) {
            assertFalse(on.isRemovable(on.classify(cluster(164, serverLogs = tag))))
        }
    }

    @Test
    fun `the content from your apps switch removes its shelf and leaves the others`() {
        val shelf = FilterSwitch.HIDE_CONTENT_FROM_APPS.shelf as ShelfMatch.Cluster
        val presentation = cluster(145)
        assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
        val on = policy(shelfClusters = setOf(shelf.case))
        val case = on.classify(presentation)
        assertTrue(on.isRemovable(case))
        assertTrue(on.isUserFilter(case))
        assertFalse(on.isRemovable(on.classify(cluster(MULTI_CONTENT_CLUSTER))))
    }

    @Test
    fun `a device deals filter leaves other shelves of the same cluster type`() {
        val shelf = FilterSwitch.HIDE_DEVICE_DEALS.shelf as ShelfMatch.ServerLog
        val on = policy(shelfMarkers = shelf.markers)
        val others =
            listOf(
                cluster(MULTI_CONTENT_CLUSTER, serverLogs = "COMIC_PRE_READ_WEBTOON"),
                cluster(MULTI_CONTENT_CLUSTER),
                cluster(247, serverLogs = "hardware_shop_all_devices_cluster"),
                cluster(62, serverLogs = "shop_destination_footer_terms_and_conditions"),
            )
        for (presentation in others) {
            assertFalse(on.isRemovable(on.classify(presentation)))
        }
    }

    @Test
    fun `a device deals marker inside the cluster payload does not classify the cluster`() {
        val on = policy(shelfMarkers = setOf(DEVICE_DEALS_MARKER))
        val presentation =
            cluster(
                MULTI_CONTENT_CLUSTER,
                payload = DEVICE_DEALS_MARKER.toByteArray(Charsets.US_ASCII),
            )
        assertFalse(on.isRemovable(on.classify(presentation)))
    }

    @Test
    fun `a sponsored shelf carrying the device deals marker stays an ad`() {
        val on = policy(shelfMarkers = setOf(DEVICE_DEALS_MARKER))
        val case =
            on.classify(cluster(MULTI_CONTENT_CLUSTER, "${DEVICE_DEALS_MARKER}_ads_slot_1"))
        assertEquals(PresentationClassifier.GENERIC_AD_CLUSTER, case)
        assertFalse(on.isUserFilter(case))
    }

    @Test
    fun `a marker shelf sentinel never collides with a cluster shelf sentinel`() {
        val both =
            policy(
                shelfClusters = setOf(SHORTS_AND_DRAMAS_CLUSTER, MULTI_CONTENT_CLUSTER),
                shelfMarkers = setOf(DEVICE_DEALS_MARKER, "other_marker"),
            )
        val clusterCases =
            listOf(SHORTS_AND_DRAMAS_CLUSTER, MULTI_CONTENT_CLUSTER).map { case ->
                both.classify(cluster(case))
            }
        val markerCases =
            listOf(DEVICE_DEALS_MARKER, "other_marker").map { marker ->
                both.classify(cluster(2, serverLogs = marker))
            }
        assertEquals(4, (clusterCases + markerCases).toSet().size)
        assertTrue(markerCases.all { both.isUserFilter(it) })
        assertEquals("shelf:cluster216", both.caseName(clusterCases.first()))
    }

    @Test
    fun `a marker inside the cluster payload does not classify the cluster`() {
        val presentation =
            cluster(2, payload = "pre_registration_games".toByteArray(Charsets.US_ASCII))
        assertFalse(everyFilterOn.isRemovable(everyFilterOn.classify(presentation)))
    }

    @Test
    fun `a sponsored cluster keeps its sponsored case whatever markers it carries`() {
        val presentation = cluster(2, serverLogs = "pre_registration_games_ads_slot_1")
        assertEquals(
            PresentationClassifier.GENERIC_AD_CLUSTER,
            everyFilterOn.classify(presentation),
        )
        assertEquals("cluster:adSlot", everyFilterOn.caseName(everyFilterOn.classify(presentation)))
    }

    private val targets =
        SampleTargets.RESOLVED.copy(
            presentationKindField = fieldRef<Presentation>("kind"),
            presentationPayloadField = fieldRef<Presentation>("payload"),
            clusterCaseField = fieldRef<Cluster>("case"),
            clusterServerLogsField = fieldRef<Cluster>("serverLogs"),
            cardKindField = fieldRef<Card>("kind"),
            cardPayloadField = fieldRef<Card>("payload"),
            byteStringToByteArrayMethod = toByteArrayRef<ByteString>(),
            protobufToByteArrayMethod = toByteArrayRef<GenericPayload>(),
        )

    private inline fun <reified T> fieldRef(name: String) = FieldRef(T::class.java.name, name)

    private inline fun <reified T> toByteArrayRef() =
        MethodRef(T::class.java.name, "toByteArray", "byte[]", emptyList())

    private fun cluster(
        case: Int,
        serverLogs: String? = null,
        payload: ByteArray? = null,
    ): Presentation =
        Presentation(
            kind = PresentationClassifier.CLUSTER_PRESENTATION,
            payload =
                Cluster(
                    case = case,
                    payload = payload?.let(::GenericPayload),
                    serverLogs = serverLogs?.let { logs -> ByteString(logs.toByteArray()) },
                ),
        )

    private fun card(
        payload: Any,
        kind: Int,
    ): Presentation =
        Presentation(
            kind = PresentationClassifier.CARD_PRESENTATION,
            payload = Card(kind = kind, payload = payload),
        )

    private inline fun <reified T> field(name: String): Field =
        T::class.java.getDeclaredField(name).apply { isAccessible = true }

    private companion object {
        const val LIVE_OPS_CARD_KIND = 32
        const val ITEM_AD_INFO_BIT = 2
        const val SHORTS_AND_DRAMAS_CLUSTER = 216
        const val MULTI_CONTENT_CLUSTER = 111
        const val DEVICE_DEALS_MARKER = "hardware_shop_deals_cluster"
    }
}
