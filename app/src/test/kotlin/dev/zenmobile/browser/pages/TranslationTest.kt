package dev.zenmobile.browser.pages

import dev.zenmobile.browser.pages.Translation.Now
import dev.zenmobile.browser.pages.Translation.Stage
import dev.zenmobile.browser.pages.Translations.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.TranslationsController.SessionTranslation.DetectedLanguages
import org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationPair
import org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationState

class TranslationTest {
    private class FakeGecko : Translation.Gecko {
        val done = mutableListOf<String>()
        val rules = mutableMapOf<String, Rule>()
        var never = false
        var end: (Boolean) -> Unit = {}
        var later: () -> Unit = {}

        override fun translate(
            from: String,
            to: String,
            onEnd: (failed: Boolean) -> Unit,
        ) {
            done += "$from-$to"
            end = onEnd
        }

        override fun restore() {
            done += "restore"
        }

        override fun readNever(onRead: (Boolean) -> Unit) = onRead(never)

        override fun writeNever(never: Boolean) {
            this.never = never
        }

        override fun ruleOf(language: String): Rule = rules[language] ?: Rule.OFFER

        override fun readRule(
            language: String,
            onRead: (Rule) -> Unit,
        ) = onRead(ruleOf(language))

        override fun setRule(
            language: String,
            rule: Rule,
        ) {
            rules[language] = rule
        }

        override fun targetFor(language: String): String? = "lt"

        override fun later(action: () -> Unit) {
            later = action
        }
    }

    private val gecko = FakeGecko()
    private val translation = Translation(gecko)

    private fun state(
        asked: String? = null,
        ready: Boolean = false,
        error: String? = null,
        page: String? = "en",
        user: String? = "lt",
        supported: Boolean = true,
    ) = TranslationState(asked?.split('-')?.let { (from, to) -> TranslationPair(from, to) }, error, DetectedLanguages(user, supported, page), ready, false)

    /** As Gecko tells it: that it begins, and then that it is done. */
    private fun translated(pair: String = "en-lt") {
        translation.told(state(pair))
        translation.told(state(pair, ready = true))
    }

    @Test
    fun `it is offered only for a language that is foreign and known to Gecko`() {
        assertEquals(Now(Stage.READY, "en", "lt"), Translation.now(state()))
        assertEquals(Stage.NONE, Translation.now(state(user = null)).stage)
        assertEquals(Stage.NONE, Translation.now(state(page = null)).stage)
        assertEquals(Stage.NONE, Translation.now(state(supported = false)).stage)
        assertEquals(Stage.NONE, Translation.now(TranslationState(null, null, null, false, false)).stage)
    }

    @Test
    fun `it goes from loading to done`() {
        translation.told(state())
        translation.open()
        translation.translate("en", "de")
        assertFalse(translation.isOpen)
        assertEquals(Now(Stage.LOADING, "en", "de"), translation.now)
        // What Gecko still tells about before that changes nothing.
        translation.told(state())
        assertEquals(Stage.LOADING, translation.now.stage)
        translation.told(state("en-de"))
        assertEquals(Stage.LOADING, translation.now.stage)
        translation.told(state("en-de", ready = true))
        assertEquals(Now(Stage.DONE, "en", "de"), translation.now)
        gecko.end(false)
        gecko.later()
        assertEquals(Stage.DONE, translation.now.stage)
    }

    @Test
    fun `a failure is told, and which languages it was about`() {
        translation.told(state())
        translation.translate("en", "de")
        translation.told(state("en-de"))
        translation.told(state(error = "engine-load-failure"))
        assertEquals(Now(Stage.FAILED, "en", "de"), translation.now)
        assertTrue(translation.isOpen)
        // Told once more, it doesn't open what the user closed.
        translation.close()
        translation.told(state(error = "engine-load-failure"))
        assertFalse(translation.isOpen)
    }

    @Test
    fun `what ends without beginning has failed too`() {
        translation.told(state())
        translation.translate("en", "lt")
        gecko.end(false)
        assertEquals(Stage.LOADING, translation.now.stage)
        gecko.later()
        assertEquals(Now(Stage.FAILED, "en", "lt"), translation.now)
        translation.translate("en", "lt")
        gecko.end(true)
        assertEquals(Stage.FAILED, translation.now.stage)
    }

    @Test
    fun `an old answer isn't about the new page`() {
        translation.told(state())
        translation.translate("en", "lt")
        translation.left("https://a.example/")
        gecko.end(true)
        assertEquals(Stage.NONE, translation.now.stage)
        assertFalse(translation.isOpen)
    }

    @Test
    fun `a page that was kept is as it was left`() {
        translated()
        translation.left("https://a.example/")
        translation.told(state(page = null))
        translation.arrived("https://b.example/")
        assertEquals(Stage.NONE, translation.now.stage)
        translation.left("https://b.example/")
        translation.arrived("https://a.example/")
        assertEquals(Now(Stage.DONE, "en", "lt"), translation.now)
        assertEquals("en", translation.language)
        // Loaded anew, it isn't translated any more.
        translation.left("https://a.example/")
        translation.told(state())
        translation.arrived("https://a.example/")
        assertEquals(Stage.READY, translation.now.stage)
    }

    @Test
    fun `it is offered by itself unless it is already translated`() {
        translation.told(state())
        translation.offered()
        assertTrue(translation.isOpen)
        translation.close()
        translation.told(state("en-lt"))
        translation.offered()
        assertFalse(translation.isOpen)
        // Said about the page before this one.
        translation.left("https://a.example/")
        translation.offered()
        assertFalse(translation.isOpen)
    }

    @Test
    fun `a page in the language of the app is translated only when asked`() {
        translation.told(state(page = "lt", user = "en"))
        translation.offered()
        assertFalse(translation.isOpen)
        assertEquals(Now(Stage.READY, "lt", "en"), translation.now)
        translation.open()
        assertTrue(translation.isOpen)
    }

    @Test
    fun `a page that stays because another one didn't come is still translated`() {
        translated()
        translation.left("https://a.example/")
        assertEquals(Stage.NONE, translation.now.stage)
        translation.ended("https://a.example/")
        assertEquals(Now(Stage.DONE, "en", "lt"), translation.now)
    }

    @Test
    fun `what becomes of a page that was left isn't told about the next one`() {
        translation.told(state("en-lt"))
        translation.left("https://a.example/")
        translation.told(state(page = null))
        translation.arrived("https://b.example/")
        translation.told(state(page = "de"))
        translation.told(state("en-lt", ready = true))
        assertEquals(Now(Stage.READY, "de", "lt"), translation.now)
        assertEquals("de", translation.language)
        // Back there, it is done.
        translation.left("https://b.example/")
        translation.arrived("https://a.example/")
        assertEquals(Now(Stage.DONE, "en", "lt"), translation.now)
    }

    @Test
    fun `nor is its failure, even while the next one is being translated`() {
        translation.told(state("en-lt"))
        translation.left("https://a.example/")
        translation.told(state(page = "de"))
        translation.arrived("https://b.example/")
        translation.told(state("de-lt", page = "de"))
        translation.told(state(error = "engine-load-failure"))
        assertEquals(Now(Stage.LOADING, "de", "lt"), translation.now)
        assertFalse(translation.isOpen)
        translation.told(state("de-lt", ready = true, page = "de"))
        assertEquals(Now(Stage.DONE, "de", "lt"), translation.now)
        translation.left("https://b.example/")
        translation.arrived("https://a.example/")
        assertEquals(Now(Stage.FAILED, "en", "lt"), translation.now)
    }

    @Test
    fun `a kept page that Gecko tells about on the way back is done`() {
        translated()
        translation.left("https://a.example/")
        translation.told(state(page = "de"))
        translation.arrived("https://b.example/")
        translation.left("https://b.example/")
        translation.told(state("en-lt", ready = true))
        assertEquals(Stage.NONE, translation.now.stage)
        translation.arrived("https://a.example/")
        assertEquals(Now(Stage.DONE, "en", "lt"), translation.now)
    }

    @Test
    fun `a page that changes its address by itself keeps its translation`() {
        translated("de-lt")
        translation.left("https://a.example/2")
        translation.told(state())
        translation.arrived("https://a.example/1")
        translation.told(state("en-lt"))
        translation.arrived("https://a.example/2")
        assertEquals(Now(Stage.LOADING, "en", "lt"), translation.now)
    }

    @Test
    fun `asked for another language, it doesn't go back to the one before`() {
        translated()
        translation.translate("en", "de")
        translation.told(state("en-lt", ready = true))
        translation.told(state("en-lt"))
        assertEquals(Now(Stage.LOADING, "en", "de"), translation.now)
        translation.told(state("en-de"))
        translation.told(state("en-de", ready = true))
        assertEquals(Now(Stage.DONE, "en", "de"), translation.now)
    }

    @Test
    fun `an offer that comes while the page is being left isn't shown on the next one`() {
        translation.told(state())
        translation.left("https://a.example/")
        translation.told(state())
        translation.offered()
        assertFalse(translation.isOpen)
        translation.arrived("https://b.example/")
        translation.offered()
        assertTrue(translation.isOpen)
    }

    @Test
    fun `a page that loaded unseen is translated by the rule once it is looked at`() {
        gecko.rules["en"] = Rule.ALWAYS
        translation.told(state(), seen = false)
        assertEquals(emptyList<String>(), gecko.done)
        translation.shown()
        assertEquals(listOf("en-lt"), gecko.done)
        // Once is enough: the user may have wanted the original since.
        translation.told(state("en-lt"))
        translation.told(state("en-lt", ready = true))
        translation.restore()
        translation.shown()
        assertEquals(listOf("en-lt", "restore"), gecko.done)
    }

    @Test
    fun `looking at it translates nothing without a rule, on a site that never is, or when Gecko saw to it`() {
        translation.told(state(), seen = false)
        translation.shown()
        gecko.rules["en"] = Rule.ALWAYS
        translation.shown()
        translation.left("https://a.example/")
        gecko.never = true
        translation.told(state(), seen = false)
        translation.shown()
        translation.left("https://b.example/")
        gecko.never = false
        translation.told(state())
        translation.shown()
        assertEquals(emptyList<String>(), gecko.done)
    }

    @Test
    fun `always translates at once, and no longer always brings back the original`() {
        translation.told(state())
        translation.setRule(Rule.ALWAYS)
        assertEquals(listOf("en-lt"), gecko.done)
        translated()
        translation.setRule(Rule.ALWAYS)
        assertEquals(listOf("en-lt"), gecko.done)
        translation.setRule(Rule.OFFER)
        assertEquals(listOf("en-lt", "restore"), gecko.done)
        assertEquals(Rule.OFFER, gecko.rules["en"])
    }

    @Test
    fun `never closes the card or brings back the original`() {
        translation.told(state())
        translation.open()
        translation.setRule(Rule.NEVER)
        assertFalse(translation.isOpen)
        assertEquals(emptyList<String>(), gecko.done)
        // It is only offered again, not done.
        translation.setRule(Rule.OFFER)
        assertEquals(emptyList<String>(), gecko.done)
        translated()
        translation.setRule(Rule.NEVER)
        assertEquals(listOf("restore"), gecko.done)
    }

    @Test
    fun `a site that is never translated goes before the language`() {
        translation.told(state())
        translation.skipHere(true)
        assertTrue(gecko.never)
        translation.setRule(Rule.ALWAYS)
        assertEquals(emptyList<String>(), gecko.done)
        translation.skipHere(false)
        assertEquals(listOf("en-lt"), gecko.done)
    }

    @Test
    fun `without a known language there is nothing to set a rule for`() {
        translation.told(state(supported = false))
        assertNull(translation.language)
        translation.setRule(Rule.ALWAYS)
        assertEquals(emptyMap<String, Rule>(), gecko.rules)
    }

    @Test
    fun `the likeliest language that isn't the page's own is translated to`() {
        val languages = Translations.Languages(listOf("en", "de"), listOf("en", "de", "lt"), listOf("sw", "lt", "en"))
        assertEquals("lt", languages.targetFor("en"))
        assertEquals("en", languages.targetFor("lt"))
        assertEquals("lt", languages.targetFor(null))
    }

    @Test
    fun `the user's languages have countries that Gecko's don't`() {
        val languages = Translations.Languages(listOf("en"), listOf("en", "zh-Hans", "zh-Hant"), listOf("en-US", "zh-TW", "zh-CN"))
        assertEquals("en", languages.targetFor("de"))
        assertEquals("zh-Hant", languages.targetFor("en"))
        assertEquals("zh-Hant", languages.targetFor("en-GB"))
        assertNull(Translations.Languages(listOf("en"), listOf("en"), listOf("en-US")).targetFor("en"))
    }

    @Test
    fun `rules are read from Gecko's own lists`() {
        assertEquals(emptyMap<String, Rule>(), Translations.rulesOf(null, ""))
        assertEquals(mapOf("en" to Rule.ALWAYS, "de" to Rule.NEVER, "fr" to Rule.NEVER), Translations.rulesOf("en, de", "de,fr"))
    }

    @Test
    fun `a site is the same in every container`() =
        assertEquals(
            listOf(
                Translations.Site("a.example", listOf("https://a.example", "https://a.example^geckoViewUserContextId=x")),
                Translations.Site("http://b.example", listOf("http://b.example")),
            ),
            Translations.sitesOf(listOf("http://b.example", "https://a.example", "https://a.example^geckoViewUserContextId=x")),
        )
}
