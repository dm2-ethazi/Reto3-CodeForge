package com.codeforge.codeforge.data.remote

import com.google.gson.JsonElement
import com.google.gson.JsonParser

/** Error estructurado del servidor con código, mensaje, detalles y referencia de trazabilidad opcionales. */
data class ApiProblem(
    val code: String?,
    val message: String?,
    val details: JsonElement?,
    val requestId: String?,
)

/** Interpreta las variantes de error en español e inglés, anidadas o planas; devuelve null ante JSON inválido. */
fun parseApiProblem(body: String?): ApiProblem? =
    runCatching {
            val root = JsonParser.parseString(body).asJsonObject
            val json = root.get("error")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
            /** Busca el primer campo primitivo entre los nombres alternativos indicados. */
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
