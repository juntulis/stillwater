package dev.zenmobile.browser.pages

/** How big a video is, in its own pixels. */
data class VideoSize(
    val width: Long,
    val height: Long,
) {
    /** Its width to its height, but no narrower or wider than Android allows a small window to be. */
    val shape: Pair<Int, Int>
        get() =
            when {
                width <= 0 || height <= 0 -> USUAL.shape
                width * 100 > height * WIDEST -> WIDEST to 100
                height * 100 > width * WIDEST -> 100 to WIDEST
                else -> width.toInt() to height.toInt()
            }

    companion object {
        /** In hundredths. Android's limit is 2.39. */
        private const val WIDEST = 238
        val USUAL = VideoSize(16, 9)
    }
}
