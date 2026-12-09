package com.codeforge.codeforge

import com.codeforge.codeforge.data.model.CharacterDetail
import com.codeforge.codeforge.data.model.mediaUrl
import com.codeforge.codeforge.data.remote.parseApiProblem
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de deserialización de fichas, ubicaciones y variantes de errores de la API. */
class DtoAndErrorsTest {
    /** Verifica que ambas variantes de error conserven mensaje y datos de trazabilidad. */
    @Test
    fun realAndReferenceErrorsRetainServerMessages() {
        val real =
            parseApiProblem(
                """
                    {"codigo":"VALIDACION",
                    "mensaje":"Nombre obligatorio",
                    "detalles":[{"campo":"nombre"}],
                    "traza_id":"trace"}
                    """
            )!!
        assertEquals("VALIDACION", real.code)
        assertEquals("Nombre obligatorio", real.message)
        assertEquals("trace", real.requestId)
        assertTrue(real.details!!.isJsonArray)
        val reference =
            parseApiProblem(
                """{"error":{"code":"FORBIDDEN","message":"Sin permiso","requestId":"reference"}}"""
            )!!
        assertEquals("Sin permiso", reference.message)
        assertEquals("FORBIDDEN", reference.code)
        assertEquals("reference", reference.requestId)
        assertNull(parseApiProblem("not JSON"))
        assertNull(parseApiProblem(null))
    }

    /** Comprueba que los campos opcionales y el contenido editorial se deserialicen correctamente. */
    @Test
    fun nullableCharacterFieldsAndEditorialAreDecoded() {
        val person =
            Gson()
                .fromJson(
                    """
                    {"id":"id",
                    "slug":"slug",
                    "nombre":"Name",
                    "casa":null,
                    "rol":null,
                    "alias":null,
                    "varita":null,
                    "editorial":null,
                    "descripcion":null,
                    "ubicacionMuggle":null,
                    "medios":{"retrato":null,
                    "autorretrato":null,
                    "video":null}}
                    """,
                    CharacterDetail::class.java,
                )
        assertNull(person.varita)
        assertNull(person.editorial)
        assertNull(person.ubicacionMuggle)
        assertEquals("SinCasa", person.summary().casa)
        assertNull(person.summary().retrato)
        assertNull(mediaUrl("https://example.org/", person.medios!!.video))
        assertEquals("slug", person.slug)
    }

    /** Verifica que ficha y ubicación usen los nombres de campo definidos por el backend. */
    @Test
    fun fullCharacterAndLocationUseBackendFieldNames() {
        val person =
            Gson()
                .fromJson(
                    """
                    {"id":"id",
                    "nombre":"Name",
                    "casa":"Gryffindor",
                    "alias":["Alias"],
                    "varita":{"madera":"Roble",
                    "nucleo":"Fénix",
                    "longitudCm":30.5},
                    "editorial":{"biografia":["Párrafo"],
                    "citas":["Cita"],
                    "curiosidades":["Dato"],
                    "etiquetas":["Tag"]},
                    "ubicacionMuggle":{"latitud":40.0,
                    "longitud":-3.0,
                    "nombreLugar":"Lugar"},
                    "medios":{"retrato":"${"a".repeat(64)}"},
                    "creadoEn":"created",
                    "actualizadoEn":"updated"}
                    """,
                    CharacterDetail::class.java,
                )
        assertEquals(30.5, person.varita!!.longitudCm!!, 0.0)
        assertEquals("Roble", person.varita.madera)
        assertEquals("Fénix", person.varita.nucleo)
        assertEquals("Párrafo", person.editorial!!.biografia!!.single())
        assertEquals("Cita", person.editorial.citas!!.single())
        assertEquals("Dato", person.editorial.curiosidades!!.single())
        assertEquals("Tag", person.editorial.etiquetas!!.single())
        assertEquals("Alias", person.alias!!.single())
        assertEquals("Lugar", person.ubicacionMuggle!!.nombreLugar)
        assertEquals("created", person.creadoEn)
        assertEquals("updated", person.actualizadoEn)
        val json = Gson().toJson(person.ubicacionMuggle)
        assertTrue(json.contains("nombreLugar"))
        assertFalse(json.contains("nombre_lugar"))
        assertNotNull(mediaUrl("https://example.org/api/", person.medios!!.retrato))
    }
}
