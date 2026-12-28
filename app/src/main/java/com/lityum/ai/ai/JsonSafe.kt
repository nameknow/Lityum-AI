package com.lityum.ai.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Null-safe kotlinx.serialization.json helpers that treat JSON `null` (`JsonNull`)
 * as Kotlin `null` instead of throwing IllegalArgumentException on `.jsonObject` /
 * `.jsonArray` / `.jsonPrimitive`.
 */
object JsonSafe {
    val lenient: Json = Json { ignoreUnknownKeys = true }

    fun parseObjectOrNull(raw: String): JsonObject? =
        runCatching { lenient.parseToJsonElement(raw) as? JsonObject }.getOrNull()
}

fun JsonElement?.asObj(): JsonObject? = this as? JsonObject

fun JsonElement?.asArr(): JsonArray? = this as? JsonArray

fun JsonElement?.asPrim(): JsonPrimitive? =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }

fun JsonObject.obj(key: String): JsonObject? = this[key].asObj()

fun JsonObject.arr(key: String): JsonArray? = this[key].asArr()

fun JsonObject.str(key: String): String? = this[key].asPrim()?.contentOrNull

fun JsonObject.int(key: String): Int? = this[key].asPrim()?.intOrNull

fun JsonObject.bool(key: String): Boolean? = this[key].asPrim()?.booleanOrNull
