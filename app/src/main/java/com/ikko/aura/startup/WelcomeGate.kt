package com.ikko.aura.startup

import android.content.Context

/**
 * Whether the first screens are shown: once, on a phone where Wisp has never been used. Kept apart from the settings, in a file of its own read at once:
 * an installation that was already there has no such file, and must never see them.
 */
object WelcomeGate {
    private const val FILE = "welcome"
    private const val STARTED = "started"
    private const val DONE = "done"

    enum class Answer { APP, WELCOME, LOOK }

    /**
     * [LOOK][Answer.LOOK]: the music was never allowed and nothing was begun, so either a new phone or one whose permission was taken back; the
     * settings tell (see [isNew]).
     */
    fun answer(mayReadMusic: Boolean, started: Boolean, done: Boolean): Answer = when {
        done -> Answer.APP
        started -> Answer.WELCOME
        mayReadMusic -> Answer.APP
        else -> Answer.LOOK
    }

    /** New: nothing in it was ever chosen. */
    fun isNew(firstName: String, photo: String?, online: Boolean, recommendations: Boolean): Boolean =
        firstName.isBlank() && photo.isNullOrBlank() && !online && !recommendations

    fun answer(context: Context, mayReadMusic: Boolean): Answer {
        val p = prefs(context)
        return answer(mayReadMusic, p.getBoolean(STARTED, false), p.getBoolean(DONE, false))
    }

    fun begin(context: Context) = prefs(context).edit().putBoolean(STARTED, true).apply()

    /** The first screens have already asked for the notifications: once is enough. */
    fun askedNotices(context: Context): Boolean = prefs(context).getBoolean(DONE, false)

    /** Written at once: a restored backup restarts the app right after. */
    fun finish(context: Context) { prefs(context).edit().putBoolean(STARTED, true).putBoolean(DONE, true).commit() }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
