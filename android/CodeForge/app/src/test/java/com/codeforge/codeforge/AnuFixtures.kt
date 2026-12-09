package com.codeforge.codeforge

import com.codeforge.codeforge.data.cache.sha256
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.msgpack.core.MessagePack
import org.msgpack.core.MessagePacker

/** Genera un archivo MessagePack .anu de prueba con SHA-256 canónico y metadatos controlados. */
fun snapshotFixture(people: String = "[]", version: Int = 1, total: Int? = null): ByteArray {
    val array = JsonParser.parseString(people).asJsonArray
    val body =
        JsonObject().apply {
            addProperty("version", version)
            addProperty("generadoEn", "2026-11-30T00:00:00Z")
            addProperty("total", total ?: array.size())
            add("personajes", array)
        }
    val canonical =
        MessagePack.newDefaultBufferPacker().use { packer ->
            packJson(packer, body)
            packer.toByteArray()
        }
    body.addProperty("sha256", sha256(canonical))
    return MessagePack.newDefaultBufferPacker().use { packer ->
        packJson(packer, body)
        packer.toByteArray()
    }
}

/** Serializa recursivamente un valor JSON en el empaquetador MessagePack de la instantánea de prueba. */
private fun packJson(packer: MessagePacker, json: JsonElement) {
    when {
        json.isJsonNull -> packer.packNil()
        json.isJsonObject -> {
            packer.packMapHeader(json.asJsonObject.size())
            json.asJsonObject.entrySet().forEach { (key, value) ->
                packer.packString(key)
                packJson(packer, value)
            }
        }
        json.isJsonArray -> {
            packer.packArrayHeader(json.asJsonArray.size())
            json.asJsonArray.forEach { packJson(packer, it) }
        }
        json.asJsonPrimitive.isNumber -> {
            val number = json.asBigDecimal
            if (number.scale() <= 0) packer.packLong(number.longValueExact())
            else packer.packDouble(number.toDouble())
        }
        json.asJsonPrimitive.isBoolean -> packer.packBoolean(json.asBoolean)
        else -> packer.packString(json.asString)
    }
}
