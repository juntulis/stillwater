package dev.zenmobile.browser.pages

import org.mozilla.geckoview.Autocomplete.LoginSelectOption
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

/** Turns what a page asks through Gecko into questions for the screen. */
internal class Prompts(
    private val pages: Pages,
    private val tabId: String,
    /** Who asks, when it isn't the site at the [url]. */
    private val name: String? = null,
    private val url: () -> String,
) : PromptDelegate {
    private fun ask(
        prompt: PromptDelegate.BasePrompt,
        site: String? = name ?: Links.site(url()),
    ): GeckoResult<PromptResponse> = PromptQuestion(tabId, site, prompt, pages.questions).also(pages.questions::add).result

    override fun onAlertPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.AlertPrompt,
    ) = ask(prompt)

    override fun onButtonPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.ButtonPrompt,
    ) = ask(prompt)

    override fun onTextPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.TextPrompt,
    ) = ask(prompt)

    /** Names the server that wants the password: it may be another one than the page's. */
    override fun onAuthPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.AuthPrompt,
    ) = ask(prompt, prompt.authOptions.uri?.let { Links.site(it) ?: it })

    override fun onChoicePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.ChoicePrompt,
    ) = ask(prompt)

    override fun onColorPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.ColorPrompt,
    ) = ask(prompt)

    override fun onDateTimePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.DateTimePrompt,
    ) = ask(prompt)

    override fun onFilePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.FilePrompt,
    ) = if (prompt.type == PromptDelegate.FilePrompt.Type.FOLDER) GeckoResult.fromValue(prompt.dismiss()) else ask(prompt)

    override fun onBeforeUnloadPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.BeforeUnloadPrompt,
    ) = ask(prompt)

    override fun onRepostConfirmPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.RepostConfirmPrompt,
    ) = ask(prompt)

    /** With nothing but a password Gecko makes up there is no question. */
    override fun onLoginSelect(
        session: GeckoSession,
        prompt: PromptDelegate.AutocompleteRequest<LoginSelectOption>,
    ) = if (prompt.saved.isEmpty()) GeckoResult.fromValue(prompt.dismiss()) else ask(prompt)

    /** The system's share screen asks the user itself. */
    override fun onSharePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.SharePrompt,
    ): GeckoResult<PromptResponse> {
        val text = listOfNotNull(prompt.text, prompt.uri).filter(String::isNotBlank).joinToString("\n")
        val shared = pages.isActive(tabId) && share(pages.context, text, prompt.title)
        return GeckoResult.fromValue(prompt.confirm(if (shared) PromptDelegate.SharePrompt.Result.SUCCESS else PromptDelegate.SharePrompt.Result.FAILURE))
    }
}
