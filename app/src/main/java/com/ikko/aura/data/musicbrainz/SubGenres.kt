package com.ikko.aura.data.musicbrainz

/** The one style an artist's page names, picked among the tags the catalogues give the artist, best first. */
internal object SubGenres {
    /**
     * The first tag that says a specific style ("K-Pop", "Shoegaze"), else the first wide one ("Pop"): nationalities, decades and what is no
     * style at all ("seen live", "my top songs", a town) are passed over. Null when none is left.
     */
    fun pick(ranked: List<String>): String? {
        val valid = ranked.filter(::isValid)
        return (valid.firstOrNull { it.trim().lowercase() !in BROAD } ?: valid.firstOrNull())?.let(::format)
    }

    private fun isValid(raw: String): Boolean {
        val t = raw.trim().lowercase()
        if (t.length < 2 || t.length > 28) return false
        if (t in NOISE) return false
        return isStyle(t)
    }

    /**
     * Whether [raw] names a style of music. Anyone can tag an artist with anything (a town, a joke, an insult), so what is written on a page is
     * what is recognised, not whatever is left once a few known bad words are taken out.
     */
    fun isStyle(raw: String): Boolean {
        val t = raw.trim().lowercase()
        if (t in PHRASES) return true
        val words = t.split(BETWEEN_WORDS).filter { it.isNotEmpty() }
        val parts = words + words.flatMap { it.split('-') }
        return parts.none { it in NEVER } && parts.any { p -> p in STYLE_WORDS || STYLE_ENDINGS.any(p::endsWith) }
    }

    private val BETWEEN_WORDS = Regex("[\\s/,]+")

    /** The words that make a style of the tag they are in ("cloud rap", "acid house"). */
    private val STYLE_WORDS = setOf(
        "rap", "trap", "drill", "grime", "hop", "hiphop", "r&b", "rnb", "pbr&b", "soul", "motown", "gospel", "blues", "funk", "funky",
        "disco", "boogie", "jazz", "swing", "bebop", "bossa", "samba", "mpb", "fado", "flamenco", "salsa", "bachata", "merengue",
        "cumbia", "latin", "latino", "reggaeton", "mariachi", "cuarteto", "tango", "zouk", "kompa", "kwaito", "amapiano", "afrobeat",
        "afrobeats", "afro", "highlife", "raï", "rai", "bhangra", "filmi", "bollywood", "schlager", "enka", "anison", "vocaloid",
        "country", "americana", "bluegrass", "folk", "reggae", "ska", "dub", "dancehall", "soca", "electro", "electronic", "electronica",
        "edm", "idm", "ebm", "techno", "trance", "rave", "jungle", "garage", "bass", "breakbeat", "breaks", "dnb", "downtempo",
        "chillout", "chillhop", "ambient", "drone", "glitch", "noise", "industrial", "minimal", "acid", "dance", "club", "eurodance",
        "eurobeat", "moombahton", "crunk", "hyphy", "chiptune", "vgm", "wonky", "indie", "alternative", "alternatif", "experimental",
        "avant-garde", "psychedelic", "psychedelia", "psych", "progressive", "emo", "grunge", "gothic", "goth", "hardcore", "screamo",
        "djent", "nwobhm", "krautrock", "lo-fi", "lofi", "classical", "classique", "baroque", "opera", "orchestral", "chamber",
        "soundtrack", "musical", "acoustic", "instrumental", "chanson", "variété", "variete", "slam", "turntablism", "ballad", "ballads",
    )

    /** "Britpop", "metalcore", "synthwave", "dubstep": the endings styles are made with. */
    private val STYLE_ENDINGS = listOf("pop", "rock", "metal", "punk", "core", "wave", "house", "step", "tronica", "clash", "gaze", "funk", "folk", "jazz")

    private val PHRASES = setOf(
        "new age", "visual kei", "pc music", "big beat", "boom bap", "doo wop", "go-go", "riot grrrl", "quiet storm", "spoken word",
        "8-bit", "trip-hop", "video game music",
    )

    /** With one of these, it is about someone or something else ("female fronted metal", "pop and chart"). */
    private val NEVER = setOf("female", "male", "singer", "cover", "covers", "songs", "auto", "idol", "cast", "download", "universal", "musicians", "chart")

    private fun format(raw: String): String {
        val t = raw.trim().lowercase()
        CASING[t]?.let { return it }
        return t.split(' ').joinToString(" ") { word ->
            word.split('-').joinToString("-") { part -> CASING[part] ?: part.replaceFirstChar { it.uppercase() } }
        }
    }

    private val NOISE = setOf(
        "seen live", "female vocalists", "male vocalists", "singer-songwriter", "singer", "vocalist",
        "japanese", "korean", "chinese", "french", "american", "british", "english", "german",
        "spanish", "italian", "canadian", "australian", "swedish", "brazilian", "indian", "russian",
        "south korean", "uk", "usa", "japan", "korea", "france",
        "asian music", "asian", "world", "world music", "international", "all", "music",
        "band", "group", "duo", "solo", "boy band", "girl group", "idol", "anime",
        "favorites", "favourite", "my favorite", "awesome", "love", "check out",
    )

    private val BROAD = setOf("pop", "rock", "electronic", "rap", "hip hop", "hip-hop", "metal", "jazz", "indie")

    private val CASING = mapOf(
        "k-pop" to "K-Pop", "kpop" to "K-Pop",
        "j-pop" to "J-Pop", "jpop" to "J-Pop",
        "j-rock" to "J-Rock", "jrock" to "J-Rock",
        "c-pop" to "C-Pop", "cpop" to "C-Pop",
        "r&b" to "R&B", "rnb" to "R&B", "contemporary r&b" to "Contemporary R&B",
        "hip hop" to "Hip-Hop", "hip-hop" to "Hip-Hop", "hiphop" to "Hip-Hop",
        "rap francais" to "Rap français", "rap français" to "Rap français", "rap fr" to "Rap français",
        "chanson francaise" to "Chanson française", "chanson française" to "Chanson française",
        "pc music" to "PC Music", "pbr&b" to "PBR&B", "vgm" to "VGM",
        "lo-fi" to "Lo-Fi", "lofi" to "Lo-Fi",
        "edm" to "EDM", "idm" to "IDM", "ebm" to "EBM", "dnb" to "DnB",
        "uk" to "UK", "us" to "US", "ost" to "OST", "mpb" to "MPB",
    )
}
