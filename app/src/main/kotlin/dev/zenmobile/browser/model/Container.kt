package dev.zenmobile.browser.model

import dev.zenmobile.browser.tr

/**
 * Cookies and sign-ins of its own, as in Firefox: a site in one container doesn't know who the user
 * is in another. Containers come from the computer; the fields are those of Zen's `container` record.
 */
data class Container(
    val id: String,
    val name: String,
    /** One of Firefox's names, such as `briefcase`. */
    val icon: String = "",
    /** One of Firefox's names, such as `blue`. */
    val color: String = "",
) {
    companion object {
        /** Firefox's own. Zen may use them without there being a record. */
        fun builtIn(id: String): Container? =
            when (id) {
                "builtin-1" -> Container(id, tr("Personal", "Asmeninis"), "fingerprint", "blue")
                "builtin-2" -> Container(id, tr("Work", "Darbas"), "briefcase", "orange")
                "builtin-3" -> Container(id, tr("Banking", "Bankininkystė"), "dollar", "green")
                "builtin-4" -> Container(id, tr("Shopping", "Apsipirkimas"), "cart", "pink")
                else -> null
            }
    }
}

/** A container by the id a tab or a workspace has, even if nothing else is known about it. */
fun BrowserState.container(id: String): Container = containers[id] ?: Container.builtIn(id) ?: Container(id, tr("Container", "Konteineris"))

/** The containers a tab can be opened in: the computer's and those in use here; Firefox's own come first. */
val BrowserState.allContainers: List<Container>
    get() = (containers.keys + containersInUse).map(::container).sortedWith(compareBy({ Container.builtIn(it.id) == null }, { it.name.lowercase() }))

internal val BrowserState.containersInUse: Set<String>
    get() = (spaces.map { it.container } + tabs.values.map { it.container }).filterNotNullTo(mutableSetOf())

/** A tab's container when it is worth showing: not when its workspace is of the same one anyway, unless [always]. */
fun BrowserState.shownContainer(
    tab: Tab,
    always: Boolean = false,
): Container? = tab.container?.takeIf { always || it != (spaceOf(tab.id) ?: currentSpace).container }?.let(::container)
