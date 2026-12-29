package dev.zenmobile.browser.ui.settings

import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr

internal fun Cards.advanced(browser: Browser) {
    val settings = browser.settings
    val engine = browser.settings.engine
    card(tr("Browsing", "Naršymas")) {
        switch(
            tr("Smooth scrolling", "Sklandus slinkimas"),
            engine.smoothScroll,
            tr(
                "When a page scrolls by itself, for example after you tap a link in its contents. Doesn't affect scrolling with your finger.",
                "Kai puslapis pats nuslenka į kitą vietą, pavyzdžiui, paspaudus turinio nuorodą. Slinkimo pirštu nekeičia.",
            ),
            "smooth scroll animacija judėjimas",
        ) { engine.smoothScroll = it }
    }
    card(tr("Media", "Medija")) {
        switch(
            tr("Allow DRM content", "Leisti DRM saugomą turinį"),
            engine.protectedMedia,
            tr(
                "Movie and music services need it, for example Netflix or Spotify. A page already open changes once reloaded.",
                "Jo reikia filmų ir muzikos paslaugoms, pavyzdžiui, Netflix ar Spotify. Jau atidarytas puslapis pasikeičia įkeltas iš naujo.",
            ),
            "widevine vaizdo įrašai muzika",
        ) { engine.protectedMedia = it }
        if (browser.pages.video.possible) {
            switch(
                tr("Picture-in-picture button", "Mygtukas „Vaizdas vaizde“"),
                settings.floatButton,
                tr(
                    "When a video is playing on a page, a button appears next to the address: the video moves into a small window, and you can keep browsing.",
                    "Kai puslapyje groja vaizdo įrašas, prie adreso atsiranda mygtukas: vaizdas pereina į mažą langą, o tu gali naršyti toliau.",
                ),
                PICTURE_WORDS,
            ) { settings.floatButton = it }
            switch(
                tr("Picture-in-picture when you leave a tab", "Vaizdas vaizde palikus skirtuką"),
                settings.floatFromTab,
                tr(
                    "A playing video moves into a small window on its own when you open another tab. It goes back into the page when you return.",
                    "Grojantis vaizdo įrašas pats pereina į mažą langą, kai atidarai kitą skirtuką. Grįžus jis grįžta į puslapį.",
                ),
                PICTURE_WORDS,
            ) { settings.floatFromTab = it }
            switch(
                tr("Picture-in-picture when you leave the browser", "Vaizdas vaizde išėjus iš naršyklės"),
                settings.floatFromApp,
                tr(
                    "When a video is playing fullscreen, it stays in a small window when you switch to another app.",
                    "Kai vaizdo įrašas rodomas per visą ekraną, išėjus į kitą programą jis lieka mažame lange.",
                ),
                PICTURE_WORDS,
            ) { settings.floatFromApp = it }
        }
    }
}

private const val PICTURE_WORDS = "picture in picture pip video langas groti"
