package dev.zenmobile.browser.pages

import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.TranslationsController.Language
import org.mozilla.geckoview.TranslationsController.RuntimeTranslation
import org.mozilla.geckoview.TranslationsController.RuntimeTranslation.ModelManagementOptions
import java.util.Locale

/** What Gecko can translate and what the user told it about that; the same for all pages. Gecko keeps it. Observable by Compose, once read. */
internal object Translations {
    enum class Rule(val value: String) {
        OFFER(RuntimeTranslation.OFFER),
        ALWAYS(RuntimeTranslation.ALWAYS),
        NEVER(RuntimeTranslation.NEVER),
    }

    /** Tags of what can be translated from and to; [preferred] are those the user is likely to want, the likeliest first. */
    class Languages(
        val from: List<String>,
        val to: List<String>,
        val preferred: List<String>,
    ) {
        /** As Gecko names it: the user's own languages also have a country, such as `en-US`. */
        fun targetFor(from: String?): String? = preferred.filter { from == null || !isSame(it, from) }.firstNotNullOfOrNull { wanted -> to.firstOrNull { isSame(it, wanted) } }

        private fun isSame(
            one: String,
            other: String,
        ): Boolean = written(Locale.forLanguageTag(one)) == written(Locale.forLanguageTag(other))

        /** Only Chinese is told apart by how it is written, and its country tells that too. */
        private fun written(locale: Locale): Pair<String, String?> = locale.language to if (locale.language == "zh") locale.script.ifEmpty { if (locale.country in TRADITIONAL) "Hant" else "Hans" } else null
    }

    /** A site that is never translated. Gecko remembers it apart for each container: these are all its [origins]. */
    data class Site(
        val name: String,
        val origins: List<String>,
    )

    /** The files that translating from and to the [language] takes. */
    class Model(
        val language: String,
        val bytes: Long,
        /** All of them are. Translating a page gets only those for one direction. */
        val isHere: Boolean,
    )

    var languages by mutableStateOf<Languages?>(null)
        private set

    /** They couldn't be read: Gecko gets the list of them from the internet. */
    var failed by mutableStateOf(false)
        private set

    /** Only those that aren't [Rule.OFFER]. */
    var rules by mutableStateOf(emptyMap<String, Rule>())
        private set
    var sites by mutableStateOf<List<Site>?>(null)
        private set
    var models by mutableStateOf<List<Model>?>(null)
        private set
    var modelsFailed by mutableStateOf(false)
        private set

    /** The languages whose files are being downloaded or deleted. */
    var busy by mutableStateOf(emptySet<String>())
        private set

    /** Those whose files couldn't be downloaded or deleted. */
    var stuck by mutableStateOf(emptySet<String>())
        private set

    fun ruleOf(language: String): Rule = rules[language] ?: Rule.OFFER

    /** The languages and the rules for them. */
    fun read() {
        failed = false
        RuntimeTranslation.listSupportedLanguages().accept(
            { found ->
                val from = found?.fromLanguages.tags()
                val to = found?.toLanguages.tags()
                if (from.isEmpty() || to.isEmpty()) {
                    failed = true
                } else {
                    RuntimeTranslation.preferredLanguages().accept({ languages = Languages(from, to, it.orEmpty()) }, { languages = Languages(from, to, emptyList()) })
                }
            },
            {
                Log.w(TAG, "Can't read the languages", it)
                failed = true
            },
        )
        readRules()
    }

    /** Straight from Gecko's preferences: its list of them leaves out the language of the phone, and never tells that it is always translated. */
    @OptIn(ExperimentalGeckoViewApi::class)
    fun readRules(onRead: () -> Unit = {}) {
        GeckoPreferenceController.getGeckoPrefs(listOf(ALWAYS, NEVER)).accept(
            { found ->
                fun textOf(name: String) = found.orEmpty().firstOrNull { it.pref == name }?.value as? String
                rules = rulesOf(textOf(ALWAYS), textOf(NEVER))
                onRead()
            },
            { Log.w(TAG, "Can't read the rules", it) },
        )
    }

    /** Of two rules for the same language Gecko obeys never. */
    internal fun rulesOf(
        always: String?,
        never: String?,
    ): Map<String, Rule> {
        fun tags(text: String?) = text.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
        return tags(always).associateWith { Rule.ALWAYS } + tags(never).associateWith { Rule.NEVER }
    }

    private fun List<Language>?.tags(): List<String> = orEmpty().map { it.code }.distinct()

    fun setRule(
        language: String,
        rule: Rule,
    ) {
        rules = if (rule == Rule.OFFER) rules - language else rules + (language to rule)
        RuntimeTranslation.setLanguageSettings(language, rule.value).orLog("Can't set the rule")
    }

    fun readSites() =
        RuntimeTranslation.getNeverTranslateSiteList().accept(
            { sites = sitesOf(it.orEmpty()) },
            {
                Log.w(TAG, "Can't read the sites", it)
                sites = emptyList()
            },
        )

    /** It may be translated again. */
    fun forget(site: Site) {
        sites = sites.orEmpty() - site
        site.origins.forEach { RuntimeTranslation.setNeverTranslateSpecifiedSite(false, it).orLog("Can't forget a site") }
    }

    fun readModels() {
        modelsFailed = false
        RuntimeTranslation.listModelDownloadStates().accept(
            { found ->
                val read = found.orEmpty().filterNotNull().mapNotNull { model -> model.language?.let { Model(it.code, model.size, model.isDownloaded) } }
                if (read.isEmpty()) modelsFailed = true else models = read
            },
            {
                Log.w(TAG, "Can't read what is downloaded", it)
                modelsFailed = true
            },
        )
    }

    /** What is downloaded can be translated without the internet. */
    fun download(language: String) = manage(setOf(language), options(RuntimeTranslation.DOWNLOAD, RuntimeTranslation.LANGUAGE).languageToManage(language).build())

    fun delete(language: String) = manage(setOf(language), options(RuntimeTranslation.DELETE, RuntimeTranslation.LANGUAGE).languageToManage(language).build())

    /** Also the files of languages that aren't here whole. */
    fun deleteAll() =
        manage(
            models
                .orEmpty()
                .filter { it.isHere }
                .map { it.language }
                .toSet(),
            options(RuntimeTranslation.DELETE, RuntimeTranslation.ALL).build(),
        )

    private fun options(
        operation: String,
        level: String,
    ) = ModelManagementOptions.Builder().operation(operation).operationLevel(level)

    private fun manage(
        languages: Set<String>,
        options: ModelManagementOptions,
    ) {
        if (languages.any { it in busy }) return
        busy = busy + languages
        stuck = stuck - languages

        fun end() {
            busy = busy - languages
            readModels()
        }
        RuntimeTranslation.manageLanguageModel(options).accept(
            { end() },
            {
                Log.w(TAG, "Can't manage the files", it)
                stuck = stuck + languages
                end()
            },
        )
    }

    /** How many bytes translating would have to download first; not told when that isn't known. */
    fun sizeOf(
        from: String,
        to: String,
        onRead: (Long) -> Unit,
    ) = RuntimeTranslation.checkPairDownloadSize(from, to).accept({ if (it != null) onRead(it) }, { Log.w(TAG, "Can't tell the size", it) })

    private fun GeckoResult<Void>.orLog(problem: String) = accept({}, { Log.w(TAG, problem, it) })

    /** Origins of Gecko end in `^` and the container when there is one. */
    internal fun sitesOf(origins: List<String>): List<Site> =
        origins
            .groupBy { it.substringBefore('^') }
            .map { (origin, all) -> Site(origin.removePrefix("https://"), all) }
            .sortedBy { it.name }

    private const val TAG = "Translations"
    private const val ALWAYS = "browser.translations.alwaysTranslateLanguages"
    private const val NEVER = "browser.translations.neverTranslateLanguages"

    /** Where Chinese is written in the traditional way. */
    private val TRADITIONAL = setOf("TW", "HK", "MO")
}
