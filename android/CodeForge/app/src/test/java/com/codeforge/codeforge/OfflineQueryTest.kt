package com.codeforge.codeforge

import com.codeforge.codeforge.data.cache.AnuCodec
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de búsqueda local y validación del contenido de instantáneas sin conexión. */
class OfflineQueryTest {
    private val people =
        """[
        {"id":"b","nombre":"Zelda","casa":"Ravenclaw","alias":["Luna"],"editorial":{"biografia":["Astronomía"]}},
        {"id":"a","nombre":"Álvaro","casa":"Gryffindor","alias":null,"medios":{"retrato":null},
         "anioNacimiento":1980,"fechaNacimiento":"1980-07-31","especie":"Humano","patronus":"Ciervo"}
    ]"""

    /** Verifica búsqueda normalizada en nombre, alias y biografía junto con el filtro de casa. */
    @Test
    fun offlineSearchSupportsAccentsAliasesBiographyAndHouseFilters() {
        val snapshot = AnuCodec.decode(snapshotFixture(people))
        assertEquals(listOf("a", "b"), snapshot.page(1, 20, null, null).elementos.map { it.id })
        assertEquals("a", snapshot.page(1, 20, "ALVARO", null).elementos.single().id)
        assertEquals("b", snapshot.page(1, 20, "luna", null).elementos.single().id)
        assertEquals("b", snapshot.page(1, 20, "astronomia", null).elementos.single().id)
        assertTrue(snapshot.page(1, 20, "Luna", "Gryffindor").elementos.isEmpty())
        assertEquals("a", snapshot.page(1, 1, null, null).elementos.single().id)
        assertEquals("b", snapshot.page(2, 1, null, null).elementos.single().id)
        assertTrue(snapshot.page(3, 1, null, null).elementos.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { snapshot.page(0, 1, null, null) }
        assertEquals(1, snapshot.page(1, 1, null, null).tamano)
        val person = snapshot.characters.first { it.id == "a" }
        assertEquals(1980, person.anioNacimiento)
        assertEquals("1980-07-31", person.fechaNacimiento)
        assertEquals("Humano", person.especie)
        assertEquals("Ciervo", person.patronus)
    }

    /** Usa el valor de casa del contrato REST y mantiene legibles las instantáneas anteriores. */
    @Test
    fun noHouseFilterMatchesCurrentAndLegacySnapshots() {
        val snapshot = AnuCodec.decode(snapshotFixture(
            """[{"id":"a","nombre":"A","casa":"Sin casa"},
                {"id":"b","nombre":"B","casa":"SinCasa"}]"""
        ))
        assertEquals(2, snapshot.page(1, 20, null, "Sin casa").elementos.size)
        assertTrue(snapshot.page(1, 20, null, "Sin casa").elementos.all { it.casa == "Sin casa" })
    }

    /**
     * Comprueba versión, total, campos obligatorios y ausencia de identificadores duplicados al decodificar
     * .anu.
     */
    @Test
    fun versionCountRequiredFieldsAndDuplicateIdsAreVerified() {
        assertThrows(IOException::class.java) {
            AnuCodec.decode(snapshotFixture(people, version = 2))
        }
        assertThrows(IOException::class.java) {
            AnuCodec.decode(snapshotFixture(people, total = 3))
        }
        assertThrows(IOException::class.java) {
            AnuCodec.decode(
                snapshotFixture("""[{"id":"a","nombre":"A"},{"id":"a","nombre":"B"}]""")
            )
        }
        assertThrows(IOException::class.java) {
            AnuCodec.decode(snapshotFixture("""[{"id":"a"}]"""))
        }
    }
}
