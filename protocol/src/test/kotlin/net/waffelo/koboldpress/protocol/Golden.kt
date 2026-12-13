package net.waffelo.koboldpress.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Golden fixtures written by `protocol/tools/generate_golden.py` from m4mmon/canon_zoemini2. */
object Golden {
    val commands: Map<String, ByteArray> by lazy {
        load("commands.json").jsonObject.mapValues { (_, v) -> v.jsonPrimitive.content.hexToBytes() }
    }

    val responses: JsonObject by lazy { load("responses.json").jsonObject }

    fun cases(group: String): List<JsonObject> = responses.getValue(group).jsonArray.map { it.jsonObject }

    private fun load(name: String): JsonElement {
        val stream = checkNotNull(Golden::class.java.getResourceAsStream("/golden/$name")) { "missing $name" }
        return Json.parseToJsonElement(stream.bufferedReader().use { it.readText() })
    }
}

fun String.hexToBytes(): ByteArray = replace(" ", "").hexToByteArray()

fun JsonObject.int(key: String): Int = getValue(key).jsonPrimitive.int

fun JsonObject.bool(key: String): Boolean = getValue(key).jsonPrimitive.boolean

fun JsonObject.str(key: String): String = getValue(key).jsonPrimitive.content

fun JsonObject.strOrNull(key: String): String? = (getValue(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

fun JsonObject.obj(key: String): JsonObject = getValue(key).jsonObject

fun JsonObject.frame(): Frame = Frame.parse(str("hex").hexToBytes())
