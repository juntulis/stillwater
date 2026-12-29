package dev.zenmobile.browser.pages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.Autocomplete.LoginSelectOption
import org.mozilla.geckoview.Autocomplete.SelectOption
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AutocompleteRequest
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptInstanceDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.WebResponse

/** Something a page asks the user. It is answered exactly once, and then leaves the list. */
sealed class Question(
    internal val tabId: String,
    /** Who asks; null when the page has no host. */
    val site: String?,
) {
    /** The user turned it down. */
    abstract fun dismiss()

    /** The page is gone. */
    internal open fun abandon() = dismiss()
}

/** A question from Gecko, which holds the page still until the answer. */
class PromptQuestion internal constructor(
    tabId: String,
    site: String?,
    prompt: BasePrompt,
    private val questions: Questions,
) : Question(tabId, site) {
    /** Changes when the page changes the choices under an open list. */
    var prompt by mutableStateOf(prompt)
        private set

    /** The system's file picker is already on screen. */
    internal var pickingFile = false

    internal val result = GeckoResult<PromptResponse>()

    init {
        listenTo(prompt)
    }

    private fun listenTo(prompt: BasePrompt) {
        prompt.delegate =
            object : PromptInstanceDelegate {
                override fun onPromptDismiss(prompt: BasePrompt) = dismiss()

                override fun onPromptUpdate(prompt: BasePrompt) {
                    listenTo(prompt)
                    this@PromptQuestion.prompt = prompt
                }
            }
    }

    /** [response] is only made when it can still be given. */
    fun answer(response: () -> PromptResponse) {
        if (questions.remove(this)) result.complete(response())
    }

    override fun dismiss() = answer { prompt.dismiss() }
}

/** The saved logins it offers for a form; null when it is about something else. The page doesn't wait for the answer. */
@Suppress("UNCHECKED_CAST") // Only logins are ever asked about.
internal val PromptQuestion.logins: AutocompleteRequest<LoginSelectOption>?
    get() = prompt as? AutocompleteRequest<LoginSelectOption>

/** Those that come from the computer. What Gecko makes up itself isn't offered: it would be saved nowhere. */
internal val AutocompleteRequest<LoginSelectOption>.saved: List<LoginSelectOption>
    get() = options.filter { it.hint and (SelectOption.Hint.GENERATED or SelectOption.Hint.FIREFOX_RELAY) == 0 }

/** Whether others could see what is sent with the form. */
internal val AutocompleteRequest<LoginSelectOption>.isInsecure: Boolean
    get() = options.any { it.hint and SelectOption.Hint.INSECURE_FORM != 0 }

/** May a link open another app? */
class AppQuestion internal constructor(
    tabId: String,
    site: String?,
    val url: String,
    private val questions: Questions,
    private val onOpen: () -> Unit,
) : Question(tabId, site) {
    fun open() {
        if (questions.remove(this)) onOpen()
    }

    override fun dismiss() {
        questions.remove(this)
    }
}

/** May a site use something of the phone? */
class PermissionQuestion internal constructor(
    tabId: String,
    site: String?,
    val want: Want,
    /** The other site in the page that wants it; empty: something in the page without an address; null: the page itself. */
    val inside: String?,
    /** Whether the answer holds until the user changes it. */
    val isRemembered: Boolean,
    /** Names of the cameras there are to choose from. */
    val cameras: List<String>,
    private val questions: Questions,
    private val onAnswer: (Answer, camera: Int) -> Unit,
) : Question(tabId, site) {
    enum class Answer {
        YES,
        NO,

        /** Neither: it isn't remembered as refused. */
        LATER,

        /** There is nobody to answer any more. */
        GONE,
    }

    /** [camera] is its place among the [cameras]. */
    fun allow(camera: Int = 0) = answer(Answer.YES, camera)

    fun refuse() = answer(Answer.NO)

    override fun dismiss() = answer(Answer.LATER)

    override fun abandon() = answer(Answer.GONE)

    private fun answer(
        answer: Answer,
        camera: Int = 0,
    ) {
        if (questions.remove(this)) onAnswer(answer, camera)
    }
}

/** What to do with the link or the picture under a long press. */
class LinkQuestion internal constructor(
    tabId: String,
    site: String?,
    val link: String?,
    /** The picture's address, when it can be opened in a tab. */
    val image: String?,
    /** Whether there is room for one more tab beside the page. */
    val opensBeside: Boolean,
    /** Whether the user wants to be offered Glance. */
    val opensOver: Boolean,
    private val questions: Questions,
    /** Null when what is there can't be downloaded the way the page would get it. */
    private val onSave: ((String, isImage: Boolean) -> Unit)? = null,
    private val onOpen: (String, Pages.Opening) -> Unit,
) : Question(tabId, site) {
    val canSave: Boolean = onSave != null

    /** Whether the link itself can be opened in a tab. */
    val opensInTab: Boolean = link != null && Links.isWeb(link)

    fun open(
        url: String,
        where: Pages.Opening = Pages.Opening.BEHIND,
    ) {
        if (questions.remove(this)) onOpen(url, where)
    }

    fun save(
        url: String,
        isImage: Boolean,
    ) {
        if (questions.remove(this)) onSave?.invoke(url, isImage)
    }

    override fun dismiss() {
        questions.remove(this)
    }
}

/** May a page give more files, though the user has done nothing for them? */
class FilesQuestion internal constructor(
    tabId: String,
    site: String?,
    private val questions: Questions,
    /** Told null when the page went away before the user decided. */
    private val onAnswer: (files: List<WebResponse>, isAllowed: Boolean?) -> Unit,
) : Question(tabId, site) {
    private val files = mutableListOf<WebResponse>()

    /** One more wants to come before there is an answer. Sites wait for it, so not too many of them. */
    internal fun add(file: WebResponse) {
        if (files.size < MAX) files += file else file.drop()
    }

    fun allow() = answer(true)

    override fun dismiss() = answer(false)

    override fun abandon() = answer(null)

    private fun answer(isAllowed: Boolean?) {
        if (questions.remove(this)) onAnswer(files, isAllowed)
    }

    private companion object {
        const val MAX = 50
    }
}

/** Unanswered questions of all pages, oldest first. Observable by Compose. */
internal class Questions {
    private val open = mutableStateListOf<Question>()

    /** What has to be answered before the page goes on. */
    fun first(tabId: String?): Question? = open.firstOrNull { it.tabId == tabId && it !in logins }

    /** Which login to fill in, if any. */
    fun login(tabId: String?): PromptQuestion? = logins.firstOrNull { it.tabId == tabId }

    private val logins: List<PromptQuestion> get() = open.filterIsInstance<PromptQuestion>().filter { it.logins != null }

    /** The question the system's file picker is open for. Its tab may be hidden by now. */
    fun pickingFile(): PromptQuestion? = open.firstNotNullOfOrNull { question -> (question as? PromptQuestion)?.takeIf { it.pickingFile } }

    fun asksForApp(tabId: String): Boolean = open.any { it is AppQuestion && it.tabId == tabId }

    fun add(question: Question) {
        open += question
    }

    /** False when it was already answered. */
    fun remove(question: Question): Boolean = open.remove(question)

    /** There are no saved logins any more. */
    fun dismissLogins() = logins.forEach(Question::dismiss)

    /** The page went away with everything it asked. */
    fun dismissAll(tabId: String) = open.filter { it.tabId == tabId }.forEach(Question::abandon)

    /** Something comes to the tab. If it is one more file, the page stays, and so does its question about them. */
    fun dismissBeforeLoad(tabId: String) = open.filter { it.tabId == tabId && it !is FilesQuestion }.forEach(Question::abandon)
}
