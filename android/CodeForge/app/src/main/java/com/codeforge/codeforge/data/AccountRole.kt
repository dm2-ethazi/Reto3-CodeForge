package com.codeforge.codeforge.data

enum class AccountRole(val canEdit: Boolean) {
    READER(false), EDITOR(true);

    companion object {
        fun fromApi(value: String?): AccountRole = when (value?.uppercase(java.util.Locale.ROOT)) {
            "EDITOR", "AUROR", "ADMIN" -> EDITOR
            else -> READER
        }
    }
}

fun validCredentials(email: String, password: String): Boolean =
    email.trim().length in 3..120 && email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) &&
        password.isNotBlank() && password.length <= 128
