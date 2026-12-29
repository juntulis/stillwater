package dev.zenmobile.browser.pages

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.concurrent.Executors

/**
 * Icons of sites. The built-in extension in `assets/icons` finds a page's icon and sends it as a small
 * PNG; raise the version in its manifest with every change, or Gecko keeps running the old one.
 */
internal class SiteIcons(
    context: Context,
    runtime: GeckoRuntime,
    /** Nothing of the page may stay on the phone. */
    private val isPeek: (tabId: String) -> Boolean,
) {
    private val directory = File(context.cacheDir, "icons")
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val memory = mutableStateMapOf<String, ImageBitmap>()

    /** Icons already looked for on disk. */
    private val requested = HashSet<String>()

    /** The extension's own page, once it is ready to draw. */
    private var painter: WebExtension.Port? = null

    /** Pictures to be drawn, until they are. */
    private val undrawn = LinkedHashSet<String>()

    /** Keys of the pictures that once were in [undrawn]: one that can't be drawn isn't tried again. */
    private val asked = HashSet<String>()

    /** Icons of pages that aren't tabs yet, by the id each would have: written when it becomes one. */
    private val unwritten = HashMap<String, IconMessage>()

    private val extension: GeckoResult<WebExtension> =
        runtime.webExtensionController.ensureBuiltIn("resource://android/assets/icons/", EXTENSION)

    init {
        io.execute(::trimDisk)
        extension.accept({ it?.setMessageDelegate(Painter(), NATIVE_APP) }, { Log.w(TAG, "No painter of icons", it) })
    }

    /** Gets `data:` pictures drawn that aren't on disk yet, for [get] to find them. */
    fun learn(pictures: Collection<String>) =
        io.execute {
            val unknown = pictures.filter { it.length <= IconMessage.MAX_URL }.associateBy(IconMessage::key).filterKeys { !File(directory, hashed(it)).exists() }
            main.post { unknown.filterKeys(asked::add).values.filter(undrawn::add).forEach(::askToDraw) }
        }

    private fun askToDraw(picture: String) {
        painter?.postMessage(JSONObject().put("url", picture))
    }

    private inner class Painter :
        WebExtension.MessageDelegate,
        WebExtension.PortDelegate {
        override fun onConnect(port: WebExtension.Port) {
            if (port.sender.environmentType != WebExtension.MessageSender.ENV_TYPE_EXTENSION) return
            port.setDelegate(this)
            painter = port
            undrawn.forEach(::askToDraw)
        }

        override fun onPortMessage(
            message: Any,
            port: WebExtension.Port,
        ) {
            val json = message as? JSONObject ?: return
            // Only what was asked for.
            if (!undrawn.remove(json.optString("url"))) return
            val drawn = IconMessage.parse(json) ?: return
            val png = drawn.png ?: return
            io.execute {
                val icon = decode(png) ?: return@execute
                write(drawn.key, png)
                main.post { if (drawn.key in requested) remember(drawn.key, icon) }
            }
        }

        override fun onDisconnect(port: WebExtension.Port) {
            if (painter === port) painter = null
        }
    }

    /** Null while unknown. Observable by Compose; the disk is read in the background. */
    operator fun get(iconUrl: String): ImageBitmap? {
        val key = IconMessage.key(iconUrl)
        memory[key]?.let { return it }
        if (requested.add(key)) {
            io.execute { read(key)?.let(::decode)?.let { main.post { remember(key, it) } } }
        }
        return null
    }

    /** Hears what the extension finds in the page. */
    fun listen(page: Page) {
        val delegate =
            object : WebExtension.MessageDelegate {
                override fun onMessage(
                    nativeApp: String,
                    message: Any,
                    sender: WebExtension.MessageSender,
                ): GeckoResult<Any>? {
                    val trusted =
                        sender.webExtension.id == EXTENSION &&
                            sender.environmentType == WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT &&
                            sender.isTopLevel
                    // The page may have moved to another site meanwhile.
                    if (!trusted || !Links.sameHost(sender.url, page.url)) return null
                    return IconMessage.parse(message as? JSONObject ?: return null)?.let { receive(it, page) }
                }
            }
        extension.accept(
            { if (it != null) page.session.webExtensionController.setMessageDelegate(it, delegate, NATIVE_APP) },
            { Log.w(TAG, "No site icons", it) },
        )
    }

    /** Answers whether the icon is known, so that the extension doesn't have to fetch it. */
    private fun receive(
        message: IconMessage,
        page: Page,
    ): GeckoResult<Any> {
        val known = GeckoResult<Any>()
        val address = page.url
        val kept = !isPeek(page.tabId)
        if (!kept && message.png != null) unwritten[page.tabId] = message
        io.execute {
            val icon = (message.png ?: read(message.key, MAX_AGE_MS))?.let(::decode)
            if (kept && icon != null && message.png != null) write(message.key, message.png)
            main.post {
                if (icon != null) {
                    remember(message.key, icon)
                    if (Links.sameHost(address, page.url)) page.iconFound(message.key)
                }
                known.complete(icon != null)
            }
        }
        return known
    }

    /** The page has become a tab. */
    fun keep(tabId: String) {
        val icon = unwritten.remove(tabId) ?: return
        io.execute { if (icon.png != null) write(icon.key, icon.png) }
    }

    fun closed(tabId: String) {
        unwritten -= tabId
    }

    private fun decode(png: ByteArray): ImageBitmap? = BitmapFactory.decodeByteArray(png, 0, png.size)?.asImageBitmap()

    private fun remember(
        key: String,
        icon: ImageBitmap,
    ) {
        if (memory.size >= MAX_IN_MEMORY) {
            memory.clear()
            requested.clear()
        }
        memory[key] = icon
    }

    private fun read(
        key: String,
        maxAge: Long = Long.MAX_VALUE,
    ): ByteArray? {
        val file = File(directory, hashed(key))
        if (System.currentTimeMillis() - file.lastModified() > maxAge) return null
        return try {
            file.readBytes()
        } catch (_: IOException) {
            null
        }
    }

    private fun write(
        key: String,
        png: ByteArray,
    ) {
        try {
            directory.mkdirs()
            // Written aside first: a half-written icon must never be found.
            val file = File(directory, "new")
            file.writeBytes(png)
            file.renameTo(File(directory, hashed(key)))
        } catch (e: IOException) {
            Log.w(TAG, "Icon not saved", e)
        }
    }

    private fun trimDisk() {
        var size = 0L
        directory.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach {
            size += it.length()
            if (size > MAX_ON_DISK) it.delete()
        }
    }

    private companion object {
        const val TAG = "Icons"
        const val EXTENSION = "icons@zenmobile.dev"
        const val NATIVE_APP = "icons"
        const val MAX_IN_MEMORY = 300
        const val MAX_ON_DISK = 16L * 1024 * 1024
        const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    }
}

/** An icon a page has: its [key] and, once the extension has drawn it, the picture. */
internal class IconMessage(
    val key: String,
    val png: ByteArray?,
) {
    companion object {
        const val MAX_SIDE = 96

        const val MAX_URL = 256 * 1024
        private const val MAX_KEY = 2048

        // 96×96 pixels take 36 KB even when nothing compresses.
        private const val MAX_PNG = 64 * 1024
        private const val PNG = "data:image/png;base64,"
        private const val KEY = "icon:"
        private val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)

        /** Null when anything is wrong: the extension runs next to untrusted pages. */
        fun parse(message: JSONObject): IconMessage? {
            val url = message.opt("url") as? String ?: return null
            if (url.length > MAX_URL || Links.scheme(url) !in setOf("http", "https", "data")) return null
            if (!message.has("png")) return IconMessage(key(url), null)
            val png = png(message.opt("png") as? String ?: return null) ?: return null
            return IconMessage(key(url), png)
        }

        /** The name of an icon: its address, or a short stand-in for `data:` and other endless ones. */
        fun key(iconUrl: String): String =
            if (iconUrl.length > MAX_KEY || iconUrl.startsWith("data:", ignoreCase = true)) KEY + hashed(iconUrl) else iconUrl

        private fun png(data: String): ByteArray? {
            if (!data.startsWith(PNG) || data.length > PNG.length + MAX_PNG * 4 / 3 + 4) return null
            val bytes =
                try {
                    Base64.getDecoder().decode(data.substring(PNG.length))
                } catch (_: IllegalArgumentException) {
                    return null
                }
            // Signature, length of the first chunk, its name, width, height.
            if (bytes.size < 24 || signature.indices.any { bytes[it] != signature[it] }) return null
            if (String(bytes, 12, 4, Charsets.US_ASCII) != "IHDR") return null
            return bytes.takeIf { side(it, 16) in 1..MAX_SIDE && side(it, 20) in 1..MAX_SIDE }
        }

        private fun side(
            bytes: ByteArray,
            at: Int,
        ): Int = (at until at + 4).fold(0) { sum, i -> (sum shl 8) or (bytes[i].toInt() and 0xff) }
    }
}
