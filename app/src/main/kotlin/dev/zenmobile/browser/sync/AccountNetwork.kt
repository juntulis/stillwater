package dev.zenmobile.browser.sync

import dev.zenmobile.sync.SyncError
import dev.zenmobile.sync.SyncHttpRequest
import dev.zenmobile.sync.SyncHttpTransport
import dev.zenmobile.sync.UrlConnectionTransport
import mozilla.appservices.viaduct.Backend
import mozilla.appservices.viaduct.ClientSettings
import mozilla.appservices.viaduct.Request
import mozilla.appservices.viaduct.Response
import mozilla.appservices.viaduct.ViaductException
import org.json.JSONObject
import java.io.IOException
import java.net.URI

/** Carries the requests of Mozilla's account library. */
internal class AccountNetwork(private val transport: SyncHttpTransport = UrlConnectionTransport()) : Backend {
    /**
     * Why the servers couldn't be asked, if they couldn't since this was last cleared. The library
     * itself often tells only that signing in failed.
     */
    @Volatile
    var trouble: Exception? = null

    /** The last request a server refused since this was last cleared, in words that may go to the log. */
    @Volatile
    var refusal: String? = null

    override suspend fun sendRequest(
        request: Request,
        settings: ClientSettings,
    ): Response {
        val answer =
            try {
                transport.execute(SyncHttpRequest(request.method.name, URI(request.url).toURL(), request.headers, request.body))
            } catch (e: IOException) {
                trouble = IOException("the account server wasn't reached")
                throw ViaductException.NetworkException(e::class.simpleName.orEmpty())
            }
        if (answer.status == TOO_MANY_REQUESTS || answer.status >= 500) trouble = SyncError.Http(answer.status)
        if (answer.status >= BAD_REQUEST) refusal = "${answer.status} ${URI(request.url).path} errno ${errno(answer.body)}"
        return Response(request.method, request.url, answer.status.toUShort(), answer.headers, answer.body)
    }

    /** The account server's own number for what went wrong. */
    private fun errno(body: ByteArray): Int? = runCatching { JSONObject(String(body)).getInt("errno") }.getOrNull()

    private companion object {
        const val BAD_REQUEST = 400
        const val TOO_MANY_REQUESTS = 429
    }
}
