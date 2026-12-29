package dev.zenmobile.browser.search

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Why an engine can't be kept as it is. */
enum class EngineProblem { NO_NAME, SAME_NAME, NO_PLACE, NOT_ON_WEB, SPACE_IN_KEYWORD, SAME_KEYWORD }

/** The engines there are: those the browser comes with, then the user's own. The default one is always there and never hidden. */
class SearchEngines(
    engines: List<SearchEngine> = SearchEngine.BUILT_IN,
    defaultId: String = engines.first().id,
) {
    val default: SearchEngine = (engines.find { it.id == defaultId } ?: engines.first()).copy(hidden = false)
    val all: List<SearchEngine> = engines.map { if (it.id == default.id) default else it }
    val shown: List<SearchEngine> get() = all.filterNot { it.hidden }

    fun withDefault(id: String) = SearchEngines(all, id)

    /** With this one added, or changed when it is already there. */
    fun with(engine: SearchEngine): SearchEngines {
        val known = all.any { it.id == engine.id }
        return SearchEngines(if (known) all.map { if (it.id == engine.id) engine else it } else all + engine, default.id)
    }

    /** Only the user's own ones can go; the others can be hidden. */
    fun without(id: String) = SearchEngines(all.filterNot { it.own && it.id == id }, default.id)

    /** Zen's "Restore Defaults": every engine the browser comes with is shown again. The user's own ones stay as they are. */
    fun restored() = SearchEngines(all.map { if (it.own) it else it.copy(hidden = false) }, default.id)

    fun byKeyword(word: String): SearchEngine? = shown.firstOrNull { engine -> engine.keywords.any { it.equals(word, ignoreCase = true) } }

    /** While a keyword such as `@google` is being typed: the engines it may become, each with that keyword. */
    fun offered(typed: String): List<Pair<SearchEngine, String>> {
        val start = typed.trim()
        if (!start.startsWith("@")) return emptyList()
        return shown.mapNotNull { engine -> engine.keywords.firstOrNull { it.startsWith(start, ignoreCase = true) }?.let { engine to it } }
    }

    /** What is wrong with an engine that is to be added or changed. */
    fun problems(engine: SearchEngine): Set<EngineProblem> =
        buildSet {
            val others = all.filter { it.id != engine.id }
            if (engine.name.isBlank()) add(EngineProblem.NO_NAME)
            if (others.any { it.name.equals(engine.name, ignoreCase = true) }) add(EngineProblem.SAME_NAME)
            if (SearchEngine.PLACE !in engine.address) add(EngineProblem.NO_PLACE) else if (!engine.onWeb) add(EngineProblem.NOT_ON_WEB)
            if (engine.keyword.any(Char::isWhitespace)) add(EngineProblem.SPACE_IN_KEYWORD)
            val taken = others.flatMap { it.keywords } + engine.given
            if (taken.any { it.equals(engine.keyword, ignoreCase = true) }) add(EngineProblem.SAME_KEYWORD)
        }

    /** Only what the user has changed, so that a newer version can bring other addresses. */
    fun toJson(): String {
        val changed = all.filter { it !in SearchEngine.BUILT_IN }
        val engines =
            changed.map { engine ->
                JSONObject().put("id", engine.id).put("keyword", engine.keyword).put("hidden", engine.hidden).apply {
                    if (engine.own) put("name", engine.name).put("address", engine.address)
                }
            }
        return JSONObject().put("default", default.id).put("engines", JSONArray(engines)).toString()
    }

    companion object {
        /** Reads [toJson]. What makes no sense is left out. */
        fun parse(json: String): SearchEngines {
            if (json.isEmpty()) return SearchEngines()
            val root =
                try {
                    JSONObject(json)
                } catch (_: JSONException) {
                    return SearchEngines()
                }
            val list = root.optJSONArray("engines") ?: JSONArray()
            val saved = (0 until list.length()).mapNotNull(list::optJSONObject).associateBy { it.optString("id") }
            val builtIn =
                SearchEngine.BUILT_IN.map { engine ->
                    val its = saved[engine.id] ?: return@map engine
                    engine.copy(keyword = its.optString("keyword"), hidden = its.optBoolean("hidden"))
                }
            val own =
                (saved - builtIn.map { it.id }.toSet())
                    .map { (id, its) -> SearchEngine(id, its.optString("name"), its.optString("address"), keyword = its.optString("keyword"), hidden = its.optBoolean("hidden")) }
                    .filter { it.id.isNotEmpty() && it.name.isNotBlank() && it.onWeb && SearchEngine.PLACE in it.address }
            return SearchEngines(builtIn + own, root.optString("default"))
        }
    }
}
