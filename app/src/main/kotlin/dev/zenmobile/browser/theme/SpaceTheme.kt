package dev.zenmobile.browser.theme

import org.json.JSONArray
import org.json.JSONObject

/** One colour point of a workspace theme, as Zen stores it in `gradientColors`. */
data class ThemeDot(
    val red: Int,
    val green: Int,
    val blue: Int,
    /** The CSS colour the user typed in Zen, painted exactly as it is; null for a colour from the wheel. */
    val custom: String? = null,
    val algorithm: String = "",
    val primary: Boolean = false,
    val lightness: Int = 50,
    /** On Zen's 342×342 wheel. */
    val x: Double = 0.0,
    val y: Double = 0.0,
    val type: String? = null,
)

/** A workspace's theme: up to three colours. No colours is Zen's plain grey. */
data class SpaceTheme(
    val dots: List<ThemeDot> = emptyList(),
    /** Zen's intensity slider, 0.25–0.8. */
    val opacity: Double = 0.5,
    /** Strength of the texture, 0–1. */
    val texture: Double = 0.0,
    val textureType: String = "grain",
) {
    /** The `theme` value of Zen's `space` record. */
    fun toJson(): JSONObject =
        JSONObject()
            .put("type", "gradient")
            .put("gradientColors", JSONArray(dots.map(::dotToJson)))
            .put("opacity", opacity)
            .put("texture", texture)
            .put("textureType", textureType)

    companion object {
        /** Anything missing or malformed falls back to its default: a theme is never a reason to lose a workspace. */
        fun fromJson(json: JSONObject?): SpaceTheme {
            if (json == null) return SpaceTheme()
            val dots = json.optJSONArray("gradientColors")
            return SpaceTheme(
                dots = dots?.let { list -> (0 until list.length()).mapNotNull { dotFromJson(list.optJSONObject(it)) } }.orEmpty(),
                opacity = json.optDouble("opacity", 0.5).takeIf(Double::isFinite)?.coerceIn(0.0, 1.0) ?: 0.5,
                texture = json.optDouble("texture", 0.0).takeIf(Double::isFinite)?.coerceIn(0.0, 1.0) ?: 0.0,
                textureType = json.optString("textureType").ifEmpty { "grain" },
            )
        }

        private fun dotToJson(dot: ThemeDot): JSONObject =
            JSONObject()
                .put("c", dot.custom ?: JSONArray(listOf(dot.red, dot.green, dot.blue)))
                .put("isCustom", dot.custom != null)
                .put("algorithm", dot.algorithm)
                .put("isPrimary", dot.primary)
                .put("lightness", dot.lightness)
                .put("position", JSONObject().put("x", dot.x).put("y", dot.y))
                .put("type", dot.type ?: JSONObject.NULL)

        private fun dotFromJson(json: JSONObject?): ThemeDot? {
            val colour = json?.opt("c") ?: return null
            val custom = colour as? String
            val rgb =
                when (colour) {
                    is JSONArray -> (0..2).map { (colour.opt(it) as? Number)?.toInt()?.coerceIn(0, 255) ?: return null }
                    is String -> hexToRgb(colour) ?: return null
                    else -> return null
                }
            val position = json.optJSONObject("position")
            return ThemeDot(
                red = rgb[0],
                green = rgb[1],
                blue = rgb[2],
                custom = custom,
                algorithm = json.optString("algorithm"),
                primary = json.optBoolean("isPrimary"),
                lightness = json.optInt("lightness", 50),
                x = place(position, "x"),
                y = place(position, "y"),
                type = json.opt("type") as? String,
            )
        }

        private fun place(
            position: JSONObject?,
            axis: String,
        ): Double = position?.optDouble(axis, 0.0)?.takeIf(Double::isFinite)?.coerceIn(-1000.0, 1000.0) ?: 0.0

        /** `#rgb`, `#rrggbb` or `#rrggbbaa` (alpha dropped); null for anything else. */
        fun hexToRgb(text: String): List<Int>? {
            val hex = text.trim().removePrefix("#").let { if (it.length == 3) it.map { c -> "$c$c" }.joinToString("") else it }
            if (hex.length != 6 && hex.length != 8 || hex.any { it.digitToIntOrNull(16) == null }) return null
            return listOf(0, 2, 4).map { hex.substring(it, it + 2).toInt(16) }
        }
    }
}
