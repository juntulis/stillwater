package dev.zenmobile.browser.model

private val LOGIN = Regex("""[^/?#\\]*@""")

/** The name and the password in an address, up to the site; empty when there are none. */
fun loginIn(url: String): String = LOGIN.matchAt(url.substringAfter("://", ""), 0)?.value.orEmpty()

/** The address as it may be shown. */
fun withoutLogin(url: String): String = url.replaceFirst(loginIn(url), "")
