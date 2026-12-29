package dev.zenmobile.browser.pages

import android.Manifest
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.StringRes
import dev.zenmobile.browser.R
import dev.zenmobile.browser.pages.PermissionQuestion.Answer
import dev.zenmobile.browser.settings.EngineSettings
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaSource

/** Something of the phone or of the user that a site has to ask for. */
enum class Want(
    /** Says what the site wants; takes its name. */
    @StringRes val text: Int,
    /** Gecko's own number for it, if it has one. */
    internal val permission: Int?,
    /** The answer holds until the user changes it. The camera and the microphone are asked about every time, and cookies again after a month. */
    val isRemembered: Boolean = permission != null,
) {
    LOCATION(R.string.pages_wants_location, PermissionDelegate.PERMISSION_GEOLOCATION),
    COOKIES(R.string.pages_wants_cookies, PermissionDelegate.PERMISSION_STORAGE_ACCESS, isRemembered = false),
    PHONE(R.string.pages_wants_phone, PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS),
    NETWORK(R.string.pages_wants_network, PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS),
    CAMERA(R.string.pages_wants_camera, null),
    MICROPHONE(R.string.pages_wants_microphone, null),
    CAMERA_AND_MICROPHONE(R.string.pages_wants_camera_and_microphone, null),
    ;

    /** What is refused one by one. */
    internal val parts: List<Want> get() = if (this == CAMERA_AND_MICROPHONE) listOf(CAMERA, MICROPHONE) else listOf(this)

    internal companion object {
        fun of(permission: Int): Want? = entries.firstOrNull { it.permission == permission }

        /** Null when neither is wanted. */
        fun of(
            camera: Boolean,
            microphone: Boolean,
        ): Want? =
            when {
                camera && microphone -> CAMERA_AND_MICROPHONE
                camera -> CAMERA
                microphone -> MICROPHONE
                else -> null
            }
    }
}

/** Lets a page use what the user allows. What there is no question for yet isn't allowed, but isn't remembered as refused either. */
internal class Permissions(
    private val pages: Pages,
    private val tabId: String,
    /** What is in the tab, not where it is going. */
    private val address: () -> String,
) : PermissionDelegate {
    private val asking = Asking(tabId, pages.questions, SystemClock::elapsedRealtime)

    /** The page that is here now. */
    private var current = 0

    /** The tab is being closed, but what was in it may go on for a moment. */
    private var closed = false

    /** The user was told that Android doesn't let the app: once is enough for a page. */
    private var told = false

    /** The user loads the page anew: it may ask anew. */
    fun forget() {
        asking.forget()
        pages.phone.forgetRefusals()
    }

    /** The page is gone; nobody waits for the answers to what it asked. */
    fun left() {
        leaving()
        pages.questions.dismissAll(tabId)
    }

    /** Something else is coming: a page, or only a file. */
    fun leaving() {
        current++
        told = false
        pages.questions.dismissBeforeLoad(tabId)
        pages.phone.forget(tabId)
    }

    /** From now on nobody is asked anything. Without this delegate Gecko would remember the site as refused. */
    fun close() {
        left()
        closed = true
    }

    /** For the camera and the microphone Gecko asks this before the page itself does, and tells the page nothing yet. */
    override fun onAndroidPermissionsRequest(
        session: GeckoSession,
        permissions: Array<out String>?,
        callback: PermissionDelegate.Callback,
    ) {
        val needed = permissions.orEmpty().toList()
        if (closed || !needed.all(pages.settings::mayAskFor)) return callback.reject()
        needPhone(needed) { allowed ->
            if (allowed) callback.grant() else callback.reject()
            if (allowed && Manifest.permission.ACCESS_LOCAL_NETWORK in needed) pages.localNetworkAllowed()
        }
    }

    override fun onContentPermissionRequest(
        session: GeckoSession,
        perm: ContentPermission,
    ): GeckoResult<Int> {
        val want = Want.of(perm.permission)
        if (want == null) {
            val silent = perm.permission == PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
            return GeckoResult.fromValue(if (silent) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_PROMPT)
        }
        val result = GeckoResult<Int>()
        // Gecko adds after `^` what kind of tab it is in.
        val asker = perm.thirdPartyOrigin?.substringBefore('^') ?: perm.uri
        when {
            want != Want.COOKIES -> answer(perm, want, asker, result)
            closed -> result.complete(Answer.GONE.value)
            else -> asking.ask(want, here(asker), asker) { answer, _ -> result.complete(answer.value) }
        }
        return result
    }

    /** The site the user is at. In a window that is still empty it is whoever writes there. */
    private fun here(asker: String): String = address().takeIf { origin(it) != null } ?: asker

    /**
     * Gecko asks even if it remembers an answer, and writes down whatever it is told: for the site the
     * user is at, even when it is another one inside the page that asks.
     */
    private fun answer(
        perm: ContentPermission,
        want: Want,
        asker: String,
        result: GeckoResult<Int>,
    ) {
        val asked = Asked(want, origin(perm.uri), origin(asker))
        val page = current

        // What is remembered may have changed while the user was thinking: here, or in another tab.
        fun tell(answer: Answer) =
            pages.writing.next { done ->
                remembered(perm) { before ->
                    result.complete(answer.value)
                    val after = asked.remembered(answer, before)
                    // Gecko gets the answer as soon as this is done, and this after it.
                    Handler(Looper.getMainLooper()).post {
                        if (after != answer.value) pages.runtime.storageController.setPermission(perm, after)
                        done()
                    }
                }
            }

        fun use(answer: Answer) {
            if (answer != Answer.YES || want != Want.LOCATION) return tell(answer)
            // Without Android's own permission Gecko would remember the site as refused.
            needPhone(PhonePermissions.LOCATION) { tell(if (page != current) Answer.GONE else if (it) Answer.YES else Answer.LATER) }
        }
        remembered(perm) { before ->
            val mayAsk = want != Want.LOCATION || (pages.settings.askLocation && pages.phone.mayHave(PhonePermissions.LOCATION))
            val settled = asked.settled(before, mayAsk)
            when {
                closed || page != current -> tell(Answer.GONE)
                settled != null -> use(settled)
                else -> asking.ask(want, perm.uri, asker) { answer, _ -> use(answer) }
            }
        }
    }

    private fun remembered(
        perm: ContentPermission,
        then: (Int) -> Unit,
    ) = pages.runtime.storageController.getPermissions(perm.uri, perm.contextId, perm.privateMode).accept(
        { all -> then(all.orEmpty().firstOrNull { it.permission == perm.permission }?.value ?: ContentPermission.VALUE_PROMPT) },
        { then(ContentPermission.VALUE_PROMPT) },
    )

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<out MediaSource>?,
        audio: Array<out MediaSource>?,
        callback: PermissionDelegate.MediaCallback,
    ) {
        val cameras = video.orEmpty().filter { it.source == MediaSource.SOURCE_CAMERA }
        val microphones = audio.orEmpty().filter { it.source == MediaSource.SOURCE_MICROPHONE }
        val want = Want.of(cameras.isNotEmpty(), microphones.isNotEmpty())
        val needed = listOfNotNull(Manifest.permission.CAMERA.takeIf { cameras.isNotEmpty() }, Manifest.permission.RECORD_AUDIO.takeIf { microphones.isNotEmpty() })
        // Neither the screen nor half of what is wanted can be given.
        val incomplete = cameras.isEmpty() != video.isNullOrEmpty() || microphones.isEmpty() != audio.isNullOrEmpty()
        if (closed || want == null || incomplete || !needed.all(pages.settings::mayAskFor)) return callback.reject()
        asking.ask(want, here(uri), uri, cameras.map { it.name.orEmpty() }) { answer, camera ->
            if (answer != Answer.YES) return@ask callback.reject()
            needPhone(needed) { allowed -> if (allowed) callback.grant(cameras.getOrNull(camera), microphones.firstOrNull()) else callback.reject() }
        }
    }

    private fun needPhone(
        permissions: List<String>,
        then: (allowed: Boolean) -> Unit,
    ) = pages.phone.need(permissions, tabId) { allowed ->
        if (allowed == false && !told) {
            told = true
            pages.say(R.string.pages_phone_refused)
        }
        then(allowed == true)
    }
}

/** Lets one thing at a time read what is remembered and write it back, so that nothing gets lost between the two. */
internal class Turns {
    private val waiting = ArrayDeque<(done: () -> Unit) -> Unit>()

    fun next(turn: (done: () -> Unit) -> Unit) {
        waiting += turn
        if (waiting.size == 1) turn(::done)
    }

    private fun done() {
        waiting.removeFirst()
        waiting.firstOrNull()?.invoke(::done)
    }
}

/** What Android is asked for only when the user lets sites ask for it. By the time it comes to the location, a site has it. */
internal fun EngineSettings.mayAskFor(permission: String): Boolean =
    when (permission) {
        Manifest.permission.CAMERA -> askCamera
        Manifest.permission.RECORD_AUDIO -> askMicrophone
        else -> true
    }
