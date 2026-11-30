package com.codeforge.codeforge.data

import com.google.gson.JsonElement
import com.google.gson.JsonParser

data class ApiProblem(
    val code: String?,
    val message: String?,
    val details: JsonElement?,
    val requestId: String?,
)

fun parseApiProblem(body: String?): ApiProblem? =
    runCatching {
            val root = JsonParser.parseString(body).asJsonObject
            val json = root.get("error")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
            fun text(vararg names: String): String? =
                names.firstNotNullOfOrNull { name ->
                    json.get(name)?.takeIf { it.isJsonPrimitive }?.asString
                }
            ApiProblem(
                text("code", "codigo"),
                text("message", "mensaje"),
                json.get("detalles"),
                text("requestId", "traza_id"),
            )
        }
        .getOrNull()
