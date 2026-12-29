package dev.zenmobile.browser.pages

import dev.zenmobile.browser.tr
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** Which name endings go with which types, as the phone knows them. */
internal class FileTypes(
    /** The usual ending for a type. */
    val ending: (type: String) -> String?,
    /** The type for an ending in small letters. */
    val type: (ending: String) -> String?,
)

/** How a file from a site is called here. A site may lie about the name, to hide what the file is or where it goes. */
internal object FileNames {
    const val UNKNOWN_TYPE = "application/octet-stream"
    private const val PAGE = "text/html"

    /** In UTF-8. A name on the phone may have 255, but Android adds something of its own while the file isn't whole. */
    private const val MAX_BYTES = 180

    /** Said about any file at all. */
    private val vague =
        setOf(UNKNOWN_TYPE, "binary/octet-stream", "application/binary", "application/download", "application/force-download", "application/unknown", "application/x-download", "text/plain")

    /** They name what made the file, not the file. */
    private val scripts = setOf("asp", "aspx", "cgi", "do", "jsp", "php")

    private val escaped = Regex("\\\\([\"\\\\])")
    private val spaces = Regex(" +")
    private val ending = Regex("(.+)\\.([A-Za-z0-9]{1,12})")

    /** The name for what came from the [url] with this `Content-Disposition` and `Content-Type`. */
    fun of(
        disposition: String?,
        url: String,
        type: String?,
        types: FileTypes,
    ): String {
        val name = clean(disposition?.let(::told).orEmpty()).ifEmpty { clean(inAddress(url)) }.ifEmpty { tr("file", "failas") }
        return shortened(withEnding(name, plain(type), types))
    }

    /** What a file with this name is. The site's word isn't taken for it: the user has only seen the name. */
    fun type(
        name: String,
        types: FileTypes,
    ): String = ending(name)?.let(types.type) ?: UNKNOWN_TYPE

    /** Whether a page came where the file called [name] was expected: to sign in, or to say that there is no such file. */
    fun isPageInstead(
        name: String,
        type: String?,
        types: FileTypes,
    ): Boolean = plain(type) == PAGE && type(withEnding(name, PAGE, types), types) != PAGE

    /** A type without its parameters, such as the encoding; null when there is none. */
    fun plain(type: String?): String? = type?.substringBefore(';')?.trim()?.lowercase()?.takeIf { '/' in it }

    /** The name with a number when it is taken; the phone doesn't tell small letters from capitals. */
    fun free(
        name: String,
        taken: Collection<String>,
    ): String {
        val names = taken.mapTo(HashSet()) { it.lowercase() }
        if (name.lowercase() !in names) return name
        val end = ending(name)?.let { ".$it" }.orEmpty().let { if (name.endsWith(".tar$it", ignoreCase = true)) name.takeLast(it.length + 4) else it }
        val start = name.dropLast(end.length)
        return generateSequence(1) { it + 1 }.map { "$start ($it)$end" }.first { it.lowercase() !in names }
    }

    /** The name in a `Content-Disposition` header (RFC 6266). */
    fun told(disposition: String): String? {
        val parts = parts(disposition)
        return parts["filename*"]?.let(::decoded) ?: parts["filename"]
    }

    private fun parts(header: String): Map<String, String> {
        val found = mutableMapOf<String, String>()
        var at = 0
        while (at < header.length) {
            val sign = header.indexOfAny(charArrayOf('=', ';'), at)
            if (sign < 0) break
            if (header[sign] == ';') {
                at = sign + 1
                continue
            }
            var start = sign + 1
            while (start < header.length && header[start].isWhitespace()) start++
            val quoted = header.getOrNull(start) == '"'
            val end = if (quoted) closing(header, start + 1) else start
            val stop = header.indexOf(';', end).let { if (it < 0) header.length else it }
            val value = if (quoted) header.substring(start + 1, end).replace(escaped, "$1") else header.substring(start, stop).trim()
            found.putIfAbsent(header.substring(at, sign).trim().lowercase(), value)
            at = stop + 1
        }
        return found
    }

    /** Where a quoted text ends: at a quote that nothing or a `;` follows. Gecko and some servers leave quotes inside as they are. */
    private fun closing(
        header: String,
        start: Int,
    ): Int {
        var at = start
        while (at < header.length) {
            if (header[at] == '\\') {
                at += 2
                continue
            }
            if (header[at] == '"') {
                var next = at + 1
                while (next < header.length && header[next].isWhitespace()) next++
                if (next == header.length || header[next] == ';') return at
                at = next
                continue
            }
            at++
        }
        return header.length
    }

    /** `UTF-8'lt'%C5%BEodis` (RFC 5987) */
    private fun decoded(value: String): String? {
        val parts = value.split('\'', limit = 3)
        val charset =
            when (parts.first().lowercase()) {
                "utf-8" -> Charsets.UTF_8
                "iso-8859-1" -> Charsets.ISO_8859_1
                else -> return null
            }
        return parts.getOrNull(2)?.let { unescaped(it, charset) }
    }

    /** Null when what is escaped isn't a text. */
    private fun unescaped(
        text: String,
        charset: Charset,
    ): String? {
        val bytes = ByteArrayOutputStream()
        var at = 0
        while (at < text.length) {
            val high = if (text[at] == '%') Character.digit(text.getOrElse(at + 1) { ' ' }, 16) else -1
            val low = if (high >= 0) Character.digit(text.getOrElse(at + 2) { ' ' }, 16) else -1
            if (low >= 0) {
                bytes.write(high * 16 + low)
                at += 3
            } else {
                val length = Character.charCount(text.codePointAt(at))
                bytes.write(text.substring(at, at + length).toByteArray(charset))
                at += length
            }
        }
        return try {
            charset.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    /** The last part of the path. */
    private fun inAddress(url: String): String {
        if (!Links.isWeb(url)) return ""
        val path = url.substringBefore('#').substringBefore('?').substringAfter("://").substringAfter('/', "")
        val last = path.trimEnd('/').substringAfterLast('/')
        return unescaped(last, Charsets.UTF_8) ?: last
    }

    /** Without folders and without signs that can't be in a name, aren't seen or turn the text around. */
    private fun clean(name: String): String =
        buildString {
            name.substringAfterLast('/').substringAfterLast('\\').codePoints().forEach { code ->
                when (Character.getType(code).toByte()) {
                    Character.CONTROL -> if (Character.isWhitespace(code)) append(' ')
                    Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE -> Unit
                    Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> append(' ')
                    else -> if (code < 128 && code.toChar() in "\"*:<>?|") append('_') else appendCodePoint(code)
                }
            }
        }.replace(spaces, " ").trim(' ', '.')

    /** The ending in small letters. */
    private fun ending(name: String): String? =
        ending
            .matchEntire(name)
            ?.groupValues
            ?.get(2)
            ?.lowercase()

    /** Adds the ending its [type] needs, unless the name already says what the file is. */
    private fun withEnding(
        name: String,
        type: String?,
        types: FileTypes,
    ): String {
        val has = ending(name)
        if (type == null || (type in vague && (has != null || type != "text/plain"))) return name
        val needs = types.ending(type) ?: return name
        val own = has?.let(types.type)
        return when {
            has == needs || own == type -> name
            has == null -> "$name.$needs"
            // Sites often give another kind of picture than the address promises.
            has in scripts || (own?.startsWith("image/") == true && type.startsWith("image/")) -> name.dropLast(has.length) + needs
            own == null -> "$name.$needs"
            else -> name
        }
    }

    private fun shortened(name: String): String {
        if (name.toByteArray().size <= MAX_BYTES) return name
        val end = ending(name)?.let { name.takeLast(it.length + 1) }.orEmpty()
        var left = MAX_BYTES - end.length
        val start =
            buildString {
                for (code in name.dropLast(end.length).codePoints()) {
                    left -= String(Character.toChars(code)).toByteArray().size
                    if (left < 0) break
                    appendCodePoint(code)
                }
            }
        return start.trimEnd(' ', '.') + end
    }
}
