package dev.zenmobile.browser.ui.settings

import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.counted
import dev.zenmobile.browser.ui.savedText

internal fun Cards.passwords(
    browser: Browser,
    nav: SettingsNav,
) {
    val engine = browser.settings.engine
    val sync = browser.sync
    val logins = sync.logins
    card(tr("Passwords", "Slaptažodžiai"), tr("Saved logins come from the computer and are kept encrypted on the phone.", "Išsaugoti prisijungimai ateina iš kompiuterio ir telefone laikomi užšifruoti.")) {
        if (sync.signedIn) {
            switch(
                tr("Get from the computer", "Imti iš kompiuterio"),
                logins.wanted,
                if (logins.wanted) {
                    val count = counted(logins.saved?.items?.size ?: 0, "login", "logins", "prisijungimas", "prisijungimai", "prisijungimų")
                    savedText(logins.state, count, logins.saved?.unreadable?.size ?: 0, "Passwords")
                } else {
                    tr("When you turn it off or sign out, they're deleted from the phone.", "Išjungus ar atsijungus iš telefono jie ištrinami.")
                },
                "sync passwords slaptažodis",
            ) { sync.want(logins, it) }
            if (logins.saved != null) savedLogins(browser, nav)
        } else {
            signIn(sync, nav)
        }
        switch(
            tr("Autofill logins", "Užpildyti prisijungimus"),
            engine.fillLogins,
            if (engine.fillLogins) {
                tr("The browser fills in the username and password by itself when one saved login fits the site.", "Vardą ir slaptažodį naršyklė įrašo pati, kai svetainei tinka vienas išsaugotas.")
            } else {
                tr("The username and password are filled in only when you choose a login.", "Vardas ir slaptažodis įrašomi tik tada, kai prisijungimą pasirenki.")
            },
            "automatiškai autofill prisijungti slaptažodis password",
        ) { engine.fillLogins = it }
    }
}
