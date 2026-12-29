package dev.zenmobile.browser.pages

import android.Manifest
import androidx.compose.runtime.mutableStateListOf
import java.util.UUID

/**
 * Android's own permissions, asked for when a page needs them. The questions are asked one after
 * another, and what the user refused isn't asked for again for an hour, or until a page is loaded
 * anew: after a few refusals Android wouldn't let the app ask at all.
 */
internal class PhonePermissions(
    private val now: () -> Long,
    private val granted: (String) -> Boolean,
) {
    class Request(
        val permissions: List<String>,
        /** The tab that needs them. */
        val tabId: String,
        /** Null: they weren't asked for, nobody needs them any more. */
        val then: (allowed: Boolean?) -> Unit,
    ) {
        /** Android's answer finds its way back by it, even to a screen that was made anew meanwhile. */
        val id: String = UUID.randomUUID().toString()

        /** The question is on the screen, and it stays there until it is answered. */
        var isAsked = false
    }

    private val waiting = mutableStateListOf<Request>()

    /** When each was refused. */
    private val refused = mutableMapOf<String, Long>()

    /** Observable by Compose. */
    val next: Request? get() = waiting.firstOrNull()

    /** Tells [then] whether these may be used; when they may not yet, the user is asked first. */
    fun need(
        permissions: List<String>,
        tabId: String,
        then: (allowed: Boolean?) -> Unit,
    ) {
        settled(permissions)?.let(then) ?: waiting.add(Request(permissions, tabId, then))
    }

    /** Whether they are there or can still be asked for. */
    fun mayHave(permissions: List<String>): Boolean = settled(permissions) != false

    /** Android is done asking. Whoever else waits for the same has its answer too. */
    fun answered(request: Request) {
        if (request !in waiting) return
        missing(request.permissions).forEach { refused[it] = now() }
        val answers = waiting.mapNotNull { other -> settled(other.permissions)?.let { other to it } }
        waiting.removeAll(answers.map { it.first })
        answers.forEach { (other, allowed) -> other.then(allowed) }
    }

    /** The user loads a page anew: it may ask anew. */
    fun forgetRefusals() = refused.clear()

    /** The page is gone. Only the question that is already on the screen is left to be answered. */
    fun forget(tabId: String) {
        val gone = waiting.filter { it.tabId == tabId && !it.isAsked }
        waiting.removeAll(gone)
        gone.forEach { it.then(null) }
    }

    /** Null: the user has to be asked. */
    private fun settled(permissions: List<String>): Boolean? {
        val missing = missing(permissions)
        return if (missing.isEmpty()) true else if (missing.any { id -> refused[id]?.let { now() - it < HOUR_MS } == true }) false else null
    }

    /** The user may give only the rough location, and sites can do with it. */
    private fun missing(permissions: List<String>): List<String> {
        val located = LOCATION.any(granted)
        return permissions.filterNot { granted(it) || (located && it in LOCATION) }
    }

    companion object {
        private const val HOUR_MS = 3_600_000L

        /** Android gives the exact one only together with the rough one. */
        val LOCATION = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}
