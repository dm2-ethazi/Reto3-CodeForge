/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import com.codeforge.anuario.modelo.DetalleError;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de los mensajes de error compartidos por los formularios.
 *
 * <p>El contrato pide que un mismo fallo se cuente igual en toda la aplicación,
 * con su pista de campos rechazados y la traza del servidor. Estas pruebas fijan
 * ese texto, que es lo que el usuario copia al avisar de un problema.</p>
 */
class AvisosTest {

    /**
     * Un error de validación resume sus campos y conserva la traza.
     */
    @Test
    void resumeElErrorConPistaYTraza() {
        ErrorApi error = new ErrorApi(400, "DATOS_INVALIDOS", "Revisa los campos", "tr-9",
                List.of(new DetalleError("nombre", "es obligatorio"),
                        new DetalleError("casa", "no existe")));

        assertEquals("Revisa los campos nombre: es obligatorio; casa: no existe (DATOS_INVALIDOS) · traza tr-9",
                Avisos.mensaje(error));
        assertTrue(!Avisos.sesionCaducada(error));
    }

    /**
     * La sesión caducada se explica sin códigos técnicos.
     */
    @Test
    void avisaDeLaSesionCaducada() {
        ErrorApi caducada = new ErrorApi(401, "NO_AUTENTICADO", "Token caducado", null, List.of());
        ErrorApi sinPermiso = new ErrorApi(403, "SIN_PERMISO", "Sin permiso", null, List.of());
        ErrorApi otro = new ErrorApi(404, "NO_ENCONTRADO", "No está", null, List.of());

        assertEquals("La sesión ha caducado. Cierra esta ventana y vuelve a entrar.", Avisos.mensaje(caducada));
        assertTrue(Avisos.mensaje(sinPermiso).contains("sesión ha caducado"));
        assertTrue(Avisos.sesionCaducada(sinPermiso));
        assertTrue(!Avisos.sesionCaducada(otro));
        assertEquals("No está (NO_ENCONTRADO)", Avisos.mensaje(otro));
    }

    /**
     * Un fallo de red añade el detalle de la conexión.
     */
    @Test
    void explicaElFalloDeConexion() {
        ExcepcionConexion conexion = new ExcepcionConexion(URI.create("http://127.0.0.1:8000"),
                new ConnectException("Connection refused"));

        String mensaje = Avisos.mensaje(conexion);

        assertTrue(mensaje.startsWith("Sin conexión con la API."), mensaje);
        assertTrue(!Avisos.sesionCaducada(conexion));
    }

    /**
     * Un fallo inesperado no deja ver la excepción.
     */
    @Test
    void tapaLosFallosInesperados() {
        assertEquals("Algo falló al guardar. Vuelve a intentarlo.",
                Avisos.mensaje(new IllegalStateException("detalle interno")));
    }

    /**
     * Los decimales aceptan coma y rechazan texto con un mensaje útil.
     */
    @Test
    void leeDecimalesConComa() {
        assertEquals(38.5, Avisos.decimal("38,5", "Longitud"));
        assertEquals(-3.7, Avisos.decimal(" -3.7 ", "Longitud"));
        assertNull(Avisos.decimal(null, "Longitud"));
        assertNull(Avisos.decimal("  ", "Longitud"));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Avisos.decimal("treinta", "Longitud"));
        assertTrue(error.getMessage().contains("número"), error.getMessage());
    }
}
