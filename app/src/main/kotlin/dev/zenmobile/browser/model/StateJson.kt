package dev.zenmobile.browser.model

import dev.zenmobile.browser.theme.SpaceTheme
import org.json.JSONArray
import org.json.JSONObject

/** [BrowserState] as the text kept on disk. */
object StateJson {
    private const val VERSION = 1

    fun encode(state: BrowserState): String =
        JSONObject()
            .put("version", VERSION)
            .put("currentSpace", state.currentSpaceId)
            .put("essentials", JSONArray(state.essentials))
            .put("spaces", JSONArray(state.spaces.map(::space)))
            .put("folders", JSONArray(state.folders.values.map(::folder)))
            .put("tabs", JSONArray(state.tabs.values.map(::tab)))
            .put("splits", JSONArray(state.splits.values.map(::split)))
            .put("closed", JSONArray(state.closed))
            .put("hidden", JSONArray(state.hidden))
            .put("recent", JSONArray(state.recent))
            .put("separateEssentials", state.separateEssentials)
            .put("containers", JSONArray(state.containers.values.map(::container)))
            .toString()

    /**
     * Reads the text back and repairs it, so that every list names only existing items, each once,
     * every split is one, and no tab is lost. Null when it is not a readable state at all.
     */
    fun decode(text: String): BrowserState? =
        runCatching {
            val json = JSONObject(text)
            if (json.getInt("version") > VERSION) return null
            val tabs = objects(json, "tabs").map(::tab).associateBy { it.id }
            val folders = objects(json, "folders").map(::folder).filter { it.id !in tabs }.associateBy { it.id }
            val spaces = objects(json, "spaces").map(::space).distinctBy { it.id }
            val closed = strings(json, "closed").toSet()
            // Older versions didn't tell what the user closed from what went along with its workspace.
            val old = !json.has("hidden")
            if (spaces.isEmpty()) return null
            repair(
                BrowserState(
                    spaces = spaces,
                    currentSpaceId = json.optString("currentSpace").takeIf { id -> spaces.any { it.id == id } } ?: spaces.first().id,
                    essentials = strings(json, "essentials"),
                    tabs = tabs,
                    folders = folders,
                    splits = if (json.has("splits")) objects(json, "splits").mapNotNull(::split).associateBy { it.id } else emptyMap(),
                    closed = if (old) emptySet() else closed,
                    hidden = if (old) closed else strings(json, "hidden").toSet(),
                    recent = strings(json, "recent"),
                    separateEssentials = json.optBoolean("separateEssentials", true),
                    containers = if (json.has("containers")) objects(json, "containers").map(::container).associateBy { it.id } else emptyMap(),
                ),
            )
        }.getOrNull()

    private fun repair(state: BrowserState): BrowserState {
        val placed = mutableSetOf<String>()
        val folders = mutableMapOf<String, Folder>()

        // Walks down from the workspaces: a folder no workspace leads to (or one inside itself) is dropped.
        fun items(ids: List<String>): List<String> =
            ids.filter { id ->
                val folder = state.folders[id]
                when {
                    id !in state.tabs && folder == null -> false
                    !placed.add(id) -> false
                    folder == null -> true
                    else -> {
                        folders[id] = folder.copy(children = items(folder.children))
                        true
                    }
                }
            }

        fun tabs(ids: List<String>): List<String> = ids.filter { it in state.tabs && placed.add(it) }

        val essentials = tabs(state.essentials)
        val spaces = state.spaces.map { it.copy(pinned = items(it.pinned), tabs = tabs(it.tabs)) }
        val lost = state.tabs.keys.filter { it !in placed }
        val whole =
            state.copy(
                essentials = essentials,
                spaces = spaces.map { if (it.id == state.currentSpaceId) it.copy(tabs = it.tabs + lost) else it },
                folders = folders,
            )
        return whole.copy(
            spaces =
                whole.spaces.map { space ->
                    if (space.selected?.let { whole.canShow(space, it) } == false) space.copy(selected = null) else space
                },
        ).tidied()
    }

    private fun space(space: Space): JSONObject =
        JSONObject()
            .put("id", space.id)
            .put("name", space.name)
            .putOpt("icon", space.icon)
            .put("theme", space.theme.toJson())
            .put("pinned", JSONArray(space.pinned))
            .put("tabs", JSONArray(space.tabs))
            .putOpt("selected", space.selected)
            .put("pinnedCollapsed", space.pinnedCollapsed)
            .putOpt("container", space.container)

    private fun space(json: JSONObject): Space =
        Space(
            id = json.getString("id"),
            name = json.optString("name"),
            icon = string(json, "icon"),
            theme = SpaceTheme.fromJson(json.optJSONObject("theme")),
            pinned = strings(json, "pinned"),
            tabs = strings(json, "tabs"),
            selected = string(json, "selected"),
            pinnedCollapsed = json.optBoolean("pinnedCollapsed"),
            container = string(json, "container"),
        )

    private fun folder(folder: Folder): JSONObject =
        JSONObject()
            .put("id", folder.id)
            .put("name", folder.name)
            .putOpt("icon", folder.icon)
            .put("children", JSONArray(folder.children))
            .put("collapsed", folder.collapsed)

    private fun folder(json: JSONObject): Folder =
        Folder(json.getString("id"), json.optString("name"), string(json, "icon"), strings(json, "children"), json.optBoolean("collapsed"))

    private fun tab(tab: Tab): JSONObject =
        JSONObject()
            .put("id", tab.id)
            .put("url", tab.url)
            .put("title", tab.title)
            .putOpt("icon", tab.iconUrl)
            .putOpt("label", tab.label)
            .putOpt("home", tab.homeUrl)
            .putOpt("container", tab.container)
            .putOpt("unsent", tab.unsent)
            .put("desktop", tab.desktop)

    private fun tab(json: JSONObject): Tab =
        Tab(
            id = json.getString("id"),
            url = json.getString("url"),
            title = json.optString("title"),
            iconUrl = string(json, "icon"),
            label = string(json, "label"),
            homeUrl = string(json, "home"),
            container = string(json, "container"),
            unsent = string(json, "unsent"),
            desktop = json.optBoolean("desktop"),
        )

    private fun container(container: Container): JSONObject =
        JSONObject().put("id", container.id).put("name", container.name).put("icon", container.icon).put("color", container.color)

    private fun container(json: JSONObject): Container =
        Container(json.getString("id"), json.optString("name"), json.optString("icon"), json.optString("color"))

    private fun split(split: Split): JSONObject =
        JSONObject().put("id", split.id).put("grid", split.grid.zen).put("layout", pane(split.layout))

    private fun split(json: JSONObject): Split? =
        (json.optJSONObject("layout")?.let(::pane) as? Pane.Line)?.let { Split.read(json.getString("id"), it, Grid.of(string(json, "grid"))) }

    private fun pane(pane: Pane): JSONObject =
        JSONObject().put("size", pane.size.toDouble()).apply {
            when (pane) {
                is Pane.Leaf -> put("tab", pane.tabId)
                is Pane.Line -> put("across", pane.across).put("panes", JSONArray(pane.panes.map(::pane)))
            }
        }

    private fun pane(json: JSONObject): Pane {
        val size = json.optDouble("size", 0.0).toFloat()
        return string(json, "tab")?.let { Pane.Leaf(it, size) } ?: Pane.Line(json.getBoolean("across"), objects(json, "panes").map(::pane), size)
    }

    private fun string(
        json: JSONObject,
        key: String,
    ): String? = json.opt(key) as? String

    private fun strings(
        json: JSONObject,
        key: String,
    ): List<String> = json.optJSONArray(key)?.let { list -> (0 until list.length()).mapNotNull { list.opt(it) as? String } }.orEmpty()

    private fun objects(
        json: JSONObject,
        key: String,
    ): List<JSONObject> = json.getJSONArray(key).let { list -> (0 until list.length()).map(list::getJSONObject) }
}
