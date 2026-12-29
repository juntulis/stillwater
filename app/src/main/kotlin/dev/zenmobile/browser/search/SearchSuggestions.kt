package dev.zenmobile.browser.search

import dev.zenmobile.browser.AddressInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.mozilla.geckoview.GeckoSession
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection

/** What others search for, as an engine tells it. Without a good answer in time there just are no suggestions. */
internal class SearchSuggestions(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val download: (address: String) -> String = ::fetch,
) {
    /** Asks the engine of [typed], in the background. */
    suspend fun ask(typed: AddressInput.Typed): List<String> {
        val address = addressFor(typed) ?: return emptyList()
        val asked = now()
        return withContext(Dispatchers.IO) {
            try {
                // Later they would only jump under the finger.
                parse(download(address), typed.words).takeIf { now() - asked <= MAX_WAIT_MS }.orEmpty()
            } catch (_: IOException) {
                emptyList()
            } catch (_: JSONException) {
                emptyList()
            } catch (_: StackOverflowError) {
                // Lists in lists in lists: it isn't an answer.
                emptyList()
            }
        }
    }

    companion object {
        /** `UrlbarPrefs`: `maxCharsForSearchSuggestions`. */
        private const val MAX_WORDS = 100
        private const val MAX_SUGGESTIONS = 5

        /**
         * Where to ask, or null when what was typed must not be sent: an address, something that looks
         * like one, or a text too short or too long to be a search. What Firefox doesn't send isn't sent here.
         */
        fun addressFor(typed: AddressInput.Typed): String? {
            if (typed.words.length !in 2..MAX_WORDS || AddressInput.looksLikeAddress(typed.words)) return null
            return typed.engine?.suggest(typed.words)?.takeIf { it.startsWith("https://") }
        }

        /** Reads an answer such as `["zen", ["zen browser", "zen garden"]]`. */
        fun parse(
            answer: String,
            words: String,
        ): List<String> {
            val list = JSONArray(answer).optJSONArray(1) ?: return emptyList()
            return (0 until list.length())
                .mapNotNull { (list.opt(it) as? String)?.trim() }
                .filter { it.length in 1..MAX_WORDS && it.none(Char::isISOControl) && !AddressInput.looksLikeAddress(it) && !it.equals(words, ignoreCase = true) }
                .distinctBy(String::lowercase)
                .take(MAX_SUGGESTIONS)
        }
    }
}

private const val MAX_WAIT_MS = 3_000L
private const val TIMEOUT_MS = 1_500
private const val MAX_BYTES = 64 * 1024

/** There are no cookies: the app sets no `CookieHandler`, and pages keep theirs in Gecko. */
private fun fetch(address: String): String {
    val connection = URI(address).toURL().openConnection() as HttpsURLConnection
    val began = System.nanoTime()
    try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.useCaches = false
        connection.instanceFollowRedirects = false
        // The system's own one would tell the phone's model.
        connection.setRequestProperty("User-Agent", GeckoSession.getDefaultUserAgent())
        if (connection.responseCode != HttpsURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
        val bytes = ByteArray(MAX_BYTES)
        var size = 0
        connection.inputStream.use {
            while (size < MAX_BYTES) {
                val read = it.read(bytes, size, MAX_BYTES - size)
                if (read < 0) return String(bytes, 0, size, Charsets.UTF_8)
                // The timeout is only for each part of it.
                if (System.nanoTime() - began > MAX_WAIT_MS * 1_000_000) throw IOException("Too slow")
                size += read
            }
        }
        throw IOException("Too long")
    } catch (e: IOException) {
        connection.disconnect()
        throw e
    }
}
