package com.codeforge.codeforge.data.session



/**
 * Permisos de la cuenta; los roles desconocidos se tratan como lectores.
 *
 * @param canEdit Indica si el rol permite modificar medios y ubicaciones.
 */
enum class AccountRole(val canEdit: Boolean) {
    /** Cuenta con acceso de consulta al anuario. */
    READER(false),
    /** Cuenta autorizada para editar medios y ubicaciones. */
    EDITOR(true);

    /** Conversión de los nombres de rol del servidor a permisos locales. */
    companion object {
        /** Reconoce EDITOR, AUROR y ADMIN; devuelve READER para cualquier otro valor o ausencia de rol. */
        fun fromApi(value: String?): AccountRole =
            when (value?.uppercase(java.util.Locale.ROOT)) {
                "EDITOR",
                "AUROR",
                "ADMIN" -> EDITOR
                else -> READER
            }
    }
}

/** Comprueba el formato y los límites locales del correo y la contraseña antes de solicitar un token. */
fun validCredentials(email: String, password: String): Boolean =
    email.trim().length in MIN_EMAIL_LENGTH..MAX_EMAIL_LENGTH &&
        email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) &&
        password.isNotBlank() &&
        password.length <= MAX_PASSWORD_LENGTH

private const val MIN_EMAIL_LENGTH = 3
private const val MAX_EMAIL_LENGTH = 120
private const val MAX_PASSWORD_LENGTH = 128
