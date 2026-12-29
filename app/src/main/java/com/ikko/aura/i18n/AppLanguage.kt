package com.ikko.aura.i18n

/** Language selectable in Settings (available in both public and private editions). */
enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    FRENCH("fr"),
    ENGLISH("en"),
    ;

    fun label(isEnglish: Boolean): String = when (this) {
        SYSTEM -> if (isEnglish) "System" else "Système"
        FRENCH -> "Français"
        ENGLISH -> "English"
    }

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SYSTEM
    }
}
