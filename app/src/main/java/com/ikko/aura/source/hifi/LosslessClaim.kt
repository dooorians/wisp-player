package com.ikko.aura.source.hifi

/** Ce qu'une source dit de la qualité d'un titre. */
enum class LosslessClaim {
    Yes, No,
    /** Elle n'en dit rien : ce n'est pas une promesse, seul le fichier peut le dire. */
    Unsaid;

    companion object {
        private val LOSSLESS = setOf("flac", "alac", "wav", "aiff", "ape")
        private val LOSSY = setOf("mp3", "mpeg", "aac", "opus", "ogg", "vorbis", "wma", "webm")

        fun of(format: String?, quality: String?): LosslessClaim {
            val f = format.orEmpty().trim().lowercase().substringAfterLast('/').removePrefix("x-")
            val q = quality.orEmpty().trim().uppercase()
            return when {
                f in LOSSLESS -> Yes
                f in LOSSY -> No
                "LOSSLESS" in q || "HI_RES" in q || "HIRES" in q -> Yes
                q.isNotEmpty() || f.isNotEmpty() -> No
                else -> Unsaid
            }
        }
    }
}
