package dev.zenmobile.browser.pages

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.zenmobile.browser.pages.Translations.Rule
import dev.zenmobile.browser.tr
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.TranslationsController.SessionTranslation
import org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationState

/** How translating one page goes, and what the user can do about it. Gecko translates on the phone itself. Observable by Compose. */
internal class Translation(private val gecko: Gecko) {
    enum class Stage {
        /** Nothing to offer: the user knows the language of the page, or nobody knows it. */
        NONE,
        READY,

        /** The languages are being downloaded or got ready. */
        LOADING,

        /** Also while the page is still being translated bit by bit. */
        DONE,
        FAILED,
    }

    /** The languages, tags such as `en`, are what the page is in and what it is translated to, or would be. */
    data class Now(
        val stage: Stage,
        val from: String? = null,
        val to: String? = null,
    ) {
        fun isSamePair(other: Now): Boolean = from == other.from && to == other.to
    }

    /** What is asked of Gecko. */
    interface Gecko {
        /** It ends when the translation has begun, [onEnd] being told whether it went wrong before that. */
        fun translate(
            from: String,
            to: String,
            onEnd: (failed: Boolean) -> Unit,
        )

        /** Loads the page as it was. */
        fun restore()

        fun readNever(onRead: (Boolean) -> Unit)

        fun writeNever(never: Boolean)

        fun ruleOf(language: String): Rule

        /** Asks Gecko for it: what [ruleOf] tells may not have been read yet. */
        fun readRule(
            language: String,
            onRead: (Rule) -> Unit,
        )

        fun setRule(
            language: String,
            rule: Rule,
        )

        /** What the user would most likely have it translated to. */
        fun targetFor(language: String): String?

        fun later(action: () -> Unit)
    }

    var now by mutableStateOf(NOTHING)
        private set

    /** What the page is written in, as far as Gecko can tell and translate it. */
    var language by mutableStateOf<String?>(null)
        private set

    /** Whether the user is being offered to translate. */
    var isOpen by mutableStateOf(false)
        private set

    /** This site is never translated. */
    var neverHere by mutableStateOf(false)
        private set

    val isTranslated: Boolean get() = now.stage == Stage.LOADING || now.stage == Stage.DONE

    /** Counts what makes the answers to earlier requests old. */
    private var turn = 0

    /** Gecko was asked to translate, and hasn't told yet that it does. */
    private var asking = false

    /** Gecko has told something about the page that is on screen now. */
    private var heard = false

    /** Another page has begun to load, and isn't here yet. */
    private var leaving = false

    /** The page could be translated, but nobody saw it then: Gecko does nothing by itself on such pages, not even later. */
    private var missed = false

    /** Pages the user may come back to, which Gecko then doesn't load anew and tells nothing about. */
    private val passed =
        object : LinkedHashMap<String, Pair<Now, String?>>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Now, String?>>) = size > MAX_PASSED
        }

    fun open() {
        isOpen = true
    }

    fun close() {
        isOpen = false
    }

    fun translate(
        from: String,
        to: String,
    ) {
        isOpen = false
        asking = true
        now = Now(Stage.LOADING, from, to)
        val turn = ++turn
        // It also ends without having begun: when it can't be, or when the page is to be loaded anew first.
        gecko.translate(from, to) { failed -> if (failed) giveUp(turn) else gecko.later { giveUp(turn) } }
    }

    /** Shows the page as its site made it. */
    fun restore() {
        isOpen = false
        asking = false
        turn++
        gecko.restore()
    }

    fun readSite() {
        val turn = turn
        gecko.readNever { if (turn == this.turn) neverHere = it }
    }

    /** For every page in the language of this one. As in Firefox, this one obeys at once. */
    fun setRule(rule: Rule) {
        val language = language ?: return
        val before = gecko.ruleOf(language)
        gecko.setRule(language, rule)
        when {
            rule == Rule.ALWAYS -> if (!neverHere) translateByRule()
            rule == Rule.NEVER -> undo()
            before == Rule.ALWAYS && isTranslated -> restore()
        }
    }

    /** Whether [never] to translate this site; the page obeys at once here too. */
    fun skipHere(never: Boolean) {
        gecko.writeNever(never)
        neverHere = never
        if (never) undo() else if (language?.let(gecko::ruleOf) == Rule.ALWAYS) translateByRule()
    }

    private fun undo() {
        if (isTranslated) restore() else close()
    }

    private fun translateByRule() {
        val from = language ?: return
        val to = now.to ?: gecko.targetFor(from) ?: return
        if (!isTranslated && from != to) translate(from, to)
    }

    /** Gecko thinks the user would like it translated. */
    fun offered() {
        // Else it is about the page before this one. Gecko goes by the phone's languages, but whoever reads this app knows its own.
        if (!leaving && now.stage == Stage.READY && now.from != tr("en", "lt")) isOpen = true
    }

    /** Gecko's news, the page being [seen] by the user or not. */
    fun told(
        state: TranslationState,
        seen: Boolean = true,
    ) {
        val next = now(state)
        val spoken = state.detectedLanguages?.takeIf { it.isDocLangTagSupported }?.docLangTag
        if (!isAboutThis(next, spoken)) return tellPassed(next, spoken)
        heard = true
        language = spoken
        when (next.stage) {
            // Gecko forgets what it was asked for.
            Stage.FAILED -> if (now.stage != Stage.FAILED) fail(now)
            Stage.LOADING, Stage.DONE -> {
                asking = false
                now = next
            }
            Stage.NONE, Stage.READY ->
                if (!asking) {
                    if (now.stage == Stage.NONE) missed = next.stage == Stage.READY && !seen
                    now = next
                }
        }
    }

    /**
     * Gecko doesn't say which page it means, and one that is only kept goes on being translated. But it always tells that it
     * begins before it tells how that ended.
     */
    private fun isAboutThis(
        next: Now,
        spoken: String?,
    ): Boolean {
        val begun = !asking && now.stage != Stage.NONE && now.stage != Stage.READY
        return when (next.stage) {
            Stage.NONE, Stage.READY -> true
            Stage.LOADING -> !asking || next.isSamePair(now)
            Stage.DONE -> begun && next.isSamePair(now)
            Stage.FAILED -> begun && spoken == language
        }
    }

    /** It is about a page that was left while it was being translated. */
    private fun tellPassed(
        next: Now,
        spoken: String?,
    ) {
        if (next.stage != Stage.DONE && next.stage != Stage.FAILED) return
        passed.entries.forEach { entry ->
            val (then, language) = entry.value
            val isIt = if (next.stage == Stage.DONE) next.isSamePair(then) else spoken == language
            if (then.stage == Stage.LOADING && isIt) entry.setValue(then.copy(stage = next.stage) to language)
        }
    }

    /** The user looks at the page now. */
    fun shown() {
        if (!missed) return
        missed = false
        val language = language ?: return
        val turn = turn
        gecko.readRule(language) { rule ->
            if (rule == Rule.ALWAYS) gecko.readNever { if (!it && turn == this.turn) translateByRule() }
        }
    }

    private fun giveUp(turn: Int) {
        if (turn == this.turn && asking) fail(now)
    }

    private fun fail(tried: Now) {
        asking = false
        now = tried.copy(stage = Stage.FAILED)
        isOpen = true
    }

    /** The page at the [address] is being replaced by another one, or loaded anew. */
    fun left(address: String) {
        if (now.stage == Stage.NONE) passed.remove(address) else passed[address] = now to language
        turn++
        asking = false
        heard = false
        leaving = true
        missed = false
        isOpen = false
        neverHere = false
        language = null
        now = NOTHING
    }

    /** The page at the [address] is the one on screen now. */
    fun arrived(address: String) {
        if (leaving) bringBack(address)
        leaving = false
    }

    /** Nothing is loading any more. If no other page has come, the one at the [address] is still there. */
    fun ended(address: String) {
        if (leaving) bringBack(address)
    }

    /** By now Gecko has told about a page that was loaded, but not about one that was only kept. */
    private fun bringBack(address: String) {
        if (heard) return
        val (now, language) = passed[address] ?: return
        this.now = now
        this.language = language
    }

    companion object {
        private val NOTHING = Now(Stage.NONE)
        private const val MAX_PASSED = 20

        /** The same as when Firefox shows its button. */
        fun now(state: TranslationState): Now {
            val asked = state.requestedTranslationPair
            val page = state.detectedLanguages
            val from = page?.docLangTag
            val to = page?.userLangTag
            return when {
                asked != null -> Now(if (state.isEngineReady == true) Stage.DONE else Stage.LOADING, asked.fromLanguage, asked.toLanguage)
                state.error != null -> Now(Stage.FAILED, from, to)
                from != null && to != null && page.isDocLangTagSupported -> Now(Stage.READY, from, to)
                else -> NOTHING
            }
        }
    }
}

/** Translates the page of the [session], and lets its [Translation] know. */
internal class GeckoTranslation(private val session: GeckoSession) : Translation.Gecko {
    private val page: SessionTranslation? get() = session.sessionTranslation
    private val main = Handler(Looper.getMainLooper())

    override fun translate(
        from: String,
        to: String,
        onEnd: (failed: Boolean) -> Unit,
    ) {
        val page = page ?: return onEnd(true)
        page.translate(from, to, null).accept(
            { onEnd(false) },
            {
                Log.w(TAG, "Can't translate", it)
                onEnd(true)
            },
        )
    }

    override fun restore() = page?.restoreOriginalPage().orLog("Can't bring back the original")

    override fun readNever(onRead: (Boolean) -> Unit) {
        page?.neverTranslateSiteSetting?.accept({ onRead(it == true) }, { Log.w(TAG, "Can't read the site's rule", it) })
    }

    override fun writeNever(never: Boolean) = page?.setNeverTranslateSiteSetting(never).orLog("Can't set the site's rule")

    override fun ruleOf(language: String): Rule = Translations.ruleOf(language)

    override fun readRule(
        language: String,
        onRead: (Rule) -> Unit,
    ) = Translations.readRules { onRead(ruleOf(language)) }

    override fun setRule(
        language: String,
        rule: Rule,
    ) = Translations.setRule(language, rule)

    override fun targetFor(language: String): String? = Translations.languages?.targetFor(language)

    override fun later(action: () -> Unit) {
        main.postDelayed(action, LATER_MS)
    }

    private fun GeckoResult<Void>?.orLog(problem: String) {
        this?.accept({}, { Log.w(TAG, problem, it) })
    }

    private companion object {
        const val TAG = "Translation"

        /** By then a page that is to be loaded anew has begun to. */
        const val LATER_MS = 3_000L
    }
}
