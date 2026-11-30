package com.codeforge.codeforge.data

enum class AccountRole(val canEdit: Boolean) {
    READER(false),
    EDITOR(true);

    companion object {
        fun fromApi(value: String?): AccountRole =
            when (value?.uppercase(java.util.Locale.ROOT)) {
                "EDITOR",
                "AUROR",
                "ADMIN" -> EDITOR
                else -> READER
            }
    }
}

fun validCredentials(email: String, password: String): Boolean =
    email.trim().length in MIN_EMAIL_LENGTH..MAX_EMAIL_LENGTH &&
        email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) &&
        password.isNotBlank() &&
        password.length <= MAX_PASSWORD_LENGTH

private const val MIN_EMAIL_LENGTH = 3
private const val MAX_EMAIL_LENGTH = 120
private const val MAX_PASSWORD_LENGTH = 128
