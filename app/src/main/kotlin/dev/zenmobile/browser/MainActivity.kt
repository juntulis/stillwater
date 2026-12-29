package dev.zenmobile.browser

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.zenmobile.browser.ui.BrowserScreen

class MainActivity : ComponentActivity() {
    private lateinit var browser: Browser

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only makes the bars see-through: their icons follow the workspace's theme, see SystemBars.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        browser = Browser.get(this, returning = savedInstanceState != null)
        // Brought back, it still has the link it was once opened with.
        val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!again) receive(intent)
        setContent { BrowserScreen(browser) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        Incoming.address(intent, browser.settings.search.engines)?.let(browser::openFromOutside)
    }

    override fun onStart() {
        super.onStart()
        browser.sync.start()
        browser.pages.extensions.keepUpToDate()
    }

    override fun onStop() {
        super.onStop()
        // Turned or unfolded, it is back at once.
        if (!isChangingConfigurations) browser.sync.stop()
        browser.saveNow()
    }
}
