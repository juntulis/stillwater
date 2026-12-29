package dev.zenmobile.browser.pages

import dev.zenmobile.browser.pages.PermissionQuestion.Answer
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/** Something wanted, and by whom. What has no address of its own (made by a script, or cut off from its site) is null. */
internal data class Asked(
    val want: Want,
    /** The site the user is at. */
    val top: String?,
    /** The site that wants it: the same, or one inside the page. */
    val asker: String?,
) {
    val isOwn: Boolean get() = top == asker

    /**
     * The answer there is without asking the user: [before] is what Gecko remembers about the site the
     * user is at. Another one in it gets to know the location only if that site lets it, so there the
     * answer is for both, as in Firefox.
     */
    fun settled(
        before: Int,
        mayAsk: Boolean = true,
    ): Answer? {
        val counts = isOwn || want == Want.LOCATION
        return when {
            counts && before == ContentPermission.VALUE_ALLOW -> Answer.YES
            counts && before == ContentPermission.VALUE_DENY -> Answer.NO
            mayAsk -> null
            else -> Answer.LATER
        }
    }

    /** What Gecko should remember about the site the user is at after this [answer]. What is inside the page answers only for itself. */
    fun remembered(
        answer: Answer,
        before: Int,
    ): Int = if (isOwn && (answer == Answer.YES || answer == Answer.NO)) answer.value else before

    /** Who else is refused together with this one: a site can have as many names under its own as it likes. */
    val refusedAs: Asked get() = copy(top = top?.let(Links::owner), asker = asker?.let(Links::owner))
}

internal val Answer.value: Int
    get() =
        when (this) {
            Answer.YES -> ContentPermission.VALUE_ALLOW
            Answer.NO -> ContentPermission.VALUE_DENY
            Answer.LATER, Answer.GONE -> ContentPermission.VALUE_PROMPT
        }

/** Scheme, host and port: who it is that asks. */
internal fun origin(address: String): String? = Links.origin(address)

/**
 * Asks the user about what the pages of one tab want, one thing at a time. The answers Gecko doesn't
 * remember are kept here, as in Firefox: for an hour, or until the user loads the page anew. So what
 * was refused can't be asked for again and again, not even by another part of the same site.
 */
internal class Asking(
    private val tabId: String,
    private val questions: Questions,
    private val now: () -> Long,
) {
    private class Request(
        val asked: Asked,
        val site: String?,
        val inside: String?,
        val cameras: List<String>,
        val then: (Answer, camera: Int) -> Unit,
    )

    /** Both by when it was. */
    private val allowed = mutableMapOf<Asked, Long>()
    private val refused = mutableMapOf<Asked, Long>()
    private val waiting = mutableListOf<Request>()
    private var asking = false

    fun forget() {
        allowed.clear()
        refused.clear()
    }

    /** [page] and [asker] are addresses. */
    fun ask(
        want: Want,
        page: String,
        asker: String,
        cameras: List<String> = emptyList(),
        then: (Answer, camera: Int) -> Unit,
    ) {
        val asked = Asked(want, origin(page), origin(asker))
        waiting += Request(asked, Links.site(page), if (asked.isOwn) null else Links.site(asker).orEmpty(), cameras, then)
        next()
    }

    private fun next() {
        while (!asking) {
            val request = waiting.firstOrNull() ?: return
            val earlier = earlier(request.asked)
            if (earlier == null) {
                show(request)
            } else {
                waiting.removeAt(0)
                request.then(if (earlier) Answer.YES else Answer.LATER, 0)
            }
        }
    }

    private fun show(request: Request) {
        asking = true
        val asked = request.asked
        val remembered = asked.isOwn && asked.want.isRemembered
        questions.add(
            PermissionQuestion(tabId, request.site, asked.want, request.inside, remembered, request.cameras, questions) { answer, camera ->
                asking = false
                note(asked, answer)
                // Another page has nothing to do with what this one was waiting for.
                val answered = waiting.filter { answer == Answer.GONE || it === request || (it.asked == asked && it.cameras == request.cameras) }
                waiting.removeAll(answered)
                answered.forEach { it.then(answer, camera) }
                next()
            },
        )
    }

    private fun note(
        asked: Asked,
        answer: Answer,
    ) = when (answer) {
        // The camera, the microphone and cookies are asked about every time.
        Answer.YES -> if (asked.want.isRemembered && !asked.isOwn) allowed[asked] = now() else Unit
        Answer.NO, Answer.LATER -> asked.want.parts.forEach { refused[asked.refusedAs.copy(want = it)] = now() }
        Answer.GONE -> Unit
    }

    /** Null: it has to be asked. Who was refused the camera doesn't get it together with the microphone either. */
    private fun earlier(asked: Asked): Boolean? {
        listOf(allowed, refused).forEach { answers -> answers.values.removeAll { now() - it >= HOUR_MS } }
        return if (asked.want.parts.any { asked.refusedAs.copy(want = it) in refused }) false else if (asked in allowed) true else null
    }

    private companion object {
        /** `privacy.temporary_permission_expire_time_ms` */
        const val HOUR_MS = 3_600_000L
    }
}
