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
        {"id":"b","nombre":"Zelda","casa":"Ravenclaw","alias":["Luna"],"descripcion":"Astronomía"},
        {"id":"a","nombre":"Álvaro","casa":"Gryffindor","alias":null,"medios":{"retrato":null}}
    ]"""

    /** Verifica búsqueda normalizada en nombre, alias y descripción junto con el filtro de casa. */
    @Test
    fun offlineSearchSupportsAccentsAliasesDescriptionsAndHouseFilters() {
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
