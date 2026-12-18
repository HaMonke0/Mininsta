package mininsta

import com.android.tools.smali.dexlib2.iface.reference.FieldReference

internal data class SuggestionRules(
    val accounts: List<FieldReference>,
    val clipsSource: FieldReference?,
    val products: List<String>,
    val paths: List<RecommendationPath>
)

internal data class RecommendationPath(
    val source: List<FieldReference>,
    val media: List<FieldReference>,
    val nestedInventory: FieldReference? = null
)

internal val recommendationSources = listOf("recommended_in_feed_recs", "recommended_end_of_feed_recs",
    "mixed_unconnected", "explore_story", "recommended_in_feed_recs_reels_unit",
    "recommended_end_of_feed_recs_reels_unit")

internal val connectedSources = listOf("connected_following", "connected_following_favorites",
    "user_connected", "user_connected_favorites", "connected_coauthored_post", "connected_group_profile",
    "connected_content_note_following", "connected_hashtag_following", "hashtag_connected")

internal fun suggestionRules(candidates: List<Candidate>, fields: MediaFields, filters: Set<HomePart>): SuggestionRules {
    val writer = fields.itemWriter
    val accounts = if (HomePart.ACCOUNTS in filters) {
        listOf("suggested_users", "suggested_top_accounts", "suggested_businesses",
            "suggested_producers", "suggested_producers_v2").map(writer::serialized).also { refs ->
            require(refs.distinct().size == refs.size && refs.map { it.type }.distinct().size == 1)
            require(refs.all { it.definingClass == fields.media.definingClass })
        }
    } else emptyList()
    val reels = HomePart.REELS in filters
    val products = buildList {
        if (HomePart.POSTS in filters) addAll(listOf("feed", "carousel_container", "multipost"))
        if (reels) add("clips")
    }
    val paths = if (products.isEmpty()) emptyList() else recommendationPaths(candidates, fields)
    val clipsSource = if (reels) {
        candidates.unique("Home Clips unit serializer") {
            method.returnType == "V" && params().size == 2 && params()[1] == fields.unit.type &&
                method in writer.calls && strings.containsAll(listOf("clips_ifu_type", "clips", "inventory_source"))
        }.serialized("inventory_source").also {
            require(it.definingClass == fields.unit.type && it.type == "Ljava/lang/String;")
        }
    } else null
    return SuggestionRules(accounts, clipsSource, products, paths)
}

private fun recommendationPaths(candidates: List<Candidate>, fields: MediaFields): List<RecommendationPath> {
    candidates.unique("Home inventory sources") {
        method.name == "<clinit>" && owner.superclass == "Ljava/lang/Enum;" &&
            strings.containsAll(recommendationSources + connectedSources)
    }
    val wrapper = fields.itemWriter.serialized("explore_story")
    val nested = candidates.unique("Home recommendation serializer") {
        method.returnType == "V" && params().size == 2 && params()[1] == wrapper.type &&
            method in fields.itemWriter.calls &&
            strings.containsAll(listOf("feed_recs_hide_reasons", "inventory_source", "media", "media_or_ad", "is_eof"))
    }
    val direct = listOf(fields.media, fields.data)
    val inventory = fields.dictWriter.serialized("inventory_source")
    val wrappedInventory = nested.serialized("inventory_source")
    require(inventory.definingClass == fields.data.type && wrappedInventory.definingClass == wrapper.type &&
        wrapper.definingClass == fields.media.definingClass &&
        inventory.type == "Ljava/lang/String;" && wrappedInventory.type == inventory.type)
    val children = listOf("media", "media_or_ad").map(nested::serialized)
    require(children.distinct().size == 2 && children.all { it.definingClass == wrapper.type && it.type == fields.media.type })
    return listOf(RecommendationPath(direct + inventory, direct)) + children.map {
        RecommendationPath(listOf(wrapper, wrappedInventory), listOf(wrapper, it, fields.data), inventory)
    }
}
