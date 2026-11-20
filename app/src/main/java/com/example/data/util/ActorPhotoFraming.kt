package com.example.data.util

import com.example.data.local.entity.ActorEntity

/**
 * Single source of truth for matching saved [ActorEntity] records against online/card performers
 * and resolving normalized photo URLs, alignment bias, and zoom framing across the entire app.
 */
object ActorPhotoFraming {
    const val DEFAULT_POS_X: Float = 50f
    const val DEFAULT_POS_Y: Float = 0f
    const val DEFAULT_ZOOM: Float = 1.0f

    data class ActorFraming(
        val imageUrl: String,
        val posX: Float,
        val posY: Float,
        val zoom: Float,
        val biasX: Float,
        val biasY: Float
    )

    fun cleanActorNameForLookup(raw: String): String {
        return raw
            .replace(Regex("\\s*\\([^)]*\\)"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeIdKey(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        if (clean.startsWith("sexmex:", ignoreCase = true) ||
            clean.startsWith("sexmex_actor:", ignoreCase = true) ||
            clean.startsWith("http://", ignoreCase = true) ||
            clean.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        return clean.lowercase()
    }

    private fun flippedTwoWordName(cleanLower: String): String? {
        val parts = cleanLower.split(' ').filter { it.isNotBlank() }
        if (parts.size != 2) return null
        return "${parts[1]} ${parts[0]}"
    }

    fun findMatchingSavedActor(
        actors: List<ActorEntity>,
        id: String? = null,
        name: String? = null
    ): ActorEntity? {
        if (actors.isEmpty()) return null
        return ActorLookupIndex(actors).find(id = id, name = name)
    }

    fun findMatchingNonSexMexActor(
        actors: List<ActorEntity>,
        id: String? = null,
        name: String? = null
    ): ActorEntity? {
        val standardActors = actors.filterNot {
            com.example.network.SexMexScraper.isSexMexActorId(it.stashDbId)
        }
        if (standardActors.isEmpty()) return null
        return ActorLookupIndex(standardActors).find(id = id, name = name)
    }

    fun findMatchingSexMexActor(
        actors: List<ActorEntity>,
        rawPerformerId: String? = null,
        name: String? = null
    ): ActorEntity? {
        val sexMexActors = actors.filter {
            com.example.network.SexMexScraper.isSexMexActorId(it.stashDbId)
        }
        if (sexMexActors.isEmpty()) return null
        val cleanRef = rawPerformerId?.trim()?.let { raw ->
            com.example.network.SexMexScraper.extractSexMexActorRef(raw) ?: raw
        }?.lowercase().orEmpty()
        if (cleanRef.isNotEmpty()) {
            sexMexActors.firstOrNull { actor ->
                val storedRef = com.example.network.SexMexScraper.extractSexMexActorRef(actor.stashDbId)?.lowercase()
                storedRef != null && storedRef == cleanRef
            }?.let { return it }
        }
        val cleanName = cleanActorNameForLookup(
            com.example.network.SexMexScraper.stripSexMexCatalogSuffix(name.orEmpty())
        ).lowercase()
        if (cleanName.isNotEmpty()) {
            sexMexActors.firstOrNull { actor ->
                val actorClean = cleanActorNameForLookup(
                    com.example.network.SexMexScraper.stripSexMexCatalogSuffix(actor.name)
                ).lowercase()
                actorClean == cleanName
            }?.let { return it }
        }
        return null
    }

    fun resolveFraming(
        savedActor: ActorEntity?,
        fallbackImageUrl: String? = null
    ): ActorFraming {
        val effectiveUrl = savedActor?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackImageUrl?.trim().orEmpty()
        val posX = (savedActor?.imagePositionX ?: DEFAULT_POS_X).coerceIn(0f, 100f)
        val posY = (savedActor?.imagePositionY ?: DEFAULT_POS_Y).coerceIn(0f, 100f)
        val zoom = (savedActor?.imageZoom ?: DEFAULT_ZOOM).coerceIn(1.0f, 3.0f)
        val biasX = (posX - 50f) / 50f
        val biasY = (posY - 50f) / 50f
        return ActorFraming(
            imageUrl = effectiveUrl,
            posX = posX,
            posY = posY,
            zoom = zoom,
            biasX = biasX,
            biasY = biasY
        )
    }

    fun toLookupIdKey(raw: String?): String? = normalizeIdKey(raw)

    fun toFlippedTwoWordKey(cleanLower: String): String? = flippedTwoWordName(cleanLower)
}

class ActorLookupIndex(val actors: List<ActorEntity>) {
    private val byLocalId = HashMap<String, ActorEntity>(actors.size * 2)
    private val byStashId = HashMap<String, ActorEntity>(actors.size * 2)
    private val byExactName = HashMap<String, ActorEntity>(actors.size * 2)
    private val byCleanName = HashMap<String, ActorEntity>(actors.size * 2)

    init {
        for (actor in actors) {
            ActorPhotoFraming.toLookupIdKey(actor.id)?.let { key ->
                byLocalId.putIfAbsent(key, actor)
            }
            ActorPhotoFraming.toLookupIdKey(actor.stashDbId)?.let { key ->
                byStashId.putIfAbsent(key, actor)
            }
            val exactLower = actor.name.trim().lowercase()
            if (exactLower.isNotEmpty()) {
                byExactName.putIfAbsent(exactLower, actor)
            }
            val cleanLower = ActorPhotoFraming.cleanActorNameForLookup(actor.name).lowercase()
            if (cleanLower.isNotEmpty()) {
                byCleanName.putIfAbsent(cleanLower, actor)
            }
        }
    }

    fun find(id: String? = null, name: String? = null): ActorEntity? {
        if (actors.isEmpty()) return null

        val idKey = ActorPhotoFraming.toLookupIdKey(id)
        if (idKey != null) {
            byLocalId[idKey]?.let { return it }
            byStashId[idKey]?.let { return it }
        }

        val rawNameLower = name?.trim()?.lowercase().orEmpty()
        if (rawNameLower.isNotEmpty()) {
            byExactName[rawNameLower]?.let { return it }
            val cleanLower = ActorPhotoFraming.cleanActorNameForLookup(rawNameLower).lowercase()
            if (cleanLower.isNotEmpty()) {
                byCleanName[cleanLower]?.let { return it }
                byExactName[cleanLower]?.let { return it }
                ActorPhotoFraming.toFlippedTwoWordKey(cleanLower)?.let { flipped ->
                    byCleanName[flipped]?.let { return it }
                    byExactName[flipped]?.let { return it }
                }
            }
        }

        return null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ActorLookupIndex) return false
        return actors == other.actors
    }

    override fun hashCode(): Int = actors.hashCode()
}
