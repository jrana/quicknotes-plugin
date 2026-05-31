package com.quicknotes.evernote

import com.quicknotes.state.QuickNotesAppState
import java.awt.Desktop
import java.net.ServerSocket
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Handles Evernote OAuth 1.0a authentication.
 *
 * Flow:
 *  1. Obtain a request token from Evernote
 *  2. Open the user's browser to the Evernote authorization page
 *  3. Listen on localhost:10500 for the OAuth callback
 *  4. Exchange the verifier for an access token + note-store URL
 *  5. Persist both in [QuickNotesAppState]
 *
 * ┌─────────────────────────────────────────────────────────────────────────┐
 * │  SETUP REQUIRED BEFORE EVERNOTE SYNC WORKS                             │
 * │  1. Register your app at https://dev.evernote.com/doc/                 │
 * │  2. Replace CONSUMER_KEY and CONSUMER_SECRET below with your values    │
 * │  3. Set SANDBOX = false when targeting production Evernote             │
 * └─────────────────────────────────────────────────────────────────────────┘
 */
class EvernoteAuthManager private constructor() {

    companion object {
        // ── Credentials — replace before use ──────────────────────────────
        private const val CONSUMER_KEY    = "your-consumer-key"
        private const val CONSUMER_SECRET = "your-consumer-secret"
        // ──────────────────────────────────────────────────────────────────

        /** Set to true to test against Evernote's sandbox environment. */
        private const val SANDBOX = false

        private val EVERNOTE_HOST
            get() = if (SANDBOX) "sandbox.evernote.com" else "www.evernote.com"

        private const val CALLBACK_PORT = 10500
        private val CALLBACK_URL get() = "http://localhost:$CALLBACK_PORT/callback"

        private val instance = EvernoteAuthManager()

        @JvmStatic
        fun getInstance(): EvernoteAuthManager = instance
    }

    // ── Public API ─────────────────────────────────────────────────────────────

    fun isAuthenticated(): Boolean = QuickNotesAppState.getInstance().hasEvernoteToken()

    /**
     * Runs the full OAuth 1.0a flow. Blocks until the user authorizes (or
     * the 2-minute timeout expires).
     *
     * @return `true` if the access token was obtained and stored successfully.
     */
    fun authenticate(): Boolean {
        return try {
            // Step 1 — Get a temporary request token
            val reqParams     = requestToken()
            val reqToken      = reqParams["oauth_token"]        ?: error("Missing oauth_token")
            val reqSecret     = reqParams["oauth_token_secret"] ?: ""

            // Step 2 — Start local callback server (before opening browser)
            val latch         = CountDownLatch(1)
            val callbackMap   = mutableMapOf<String, String>()
            val serverSocket  = startCallbackServer(latch, callbackMap)

            // Step 3 — Open browser to Evernote authorization page
            val authUrl = "https://$EVERNOTE_HOST/OAuth.action?oauth_token=${urlEncode(reqToken)}"
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI(authUrl))
            }

            // Step 4 — Wait up to 2 minutes for the callback
            val callbackReceived = latch.await(2, TimeUnit.MINUTES)
            runCatching { serverSocket.close() }
            if (!callbackReceived) return false

            val verifier      = callbackMap["oauth_verifier"] ?: return false
            val returnedToken = callbackMap["oauth_token"]    ?: return false

            // Step 5 — Exchange for access token
            val accParams     = accessToken(returnedToken, reqSecret, verifier)
            val token         = accParams["oauth_token"]          ?: return false
            val noteStoreUrl  = accParams["edam_noteStoreUrl"]
                ?.let { urlDecode(it) }
                ?: return false

            // Step 6 — Persist
            QuickNotesAppState.getInstance().apply {
                evernoteToken       = token
                evernoteNoteStoreUrl = noteStoreUrl
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /** Clears stored credentials. */
    fun disconnect() {
        QuickNotesAppState.getInstance().apply {
            evernoteToken        = ""
            evernoteNoteStoreUrl = ""
        }
    }

    // ── OAuth helpers ──────────────────────────────────────────────────────────

    private fun requestToken(): Map<String, String> {
        val params = oauthBaseParams(callbackUrl = CALLBACK_URL)
        params["oauth_signature"] = sign("GET", "https://$EVERNOTE_HOST/oauth", params, "")
        return httpGet("https://$EVERNOTE_HOST/oauth", params)
    }

    private fun accessToken(token: String, tokenSecret: String, verifier: String): Map<String, String> {
        val params = oauthBaseParams().also {
            it["oauth_token"]    = token
            it["oauth_verifier"] = verifier
        }
        params["oauth_signature"] = sign("GET", "https://$EVERNOTE_HOST/oauth", params, tokenSecret)
        return httpGet("https://$EVERNOTE_HOST/oauth", params)
    }

    private fun oauthBaseParams(callbackUrl: String? = null): MutableMap<String, String> =
        mutableMapOf(
            "oauth_consumer_key"     to CONSUMER_KEY,
            "oauth_signature_method" to "HMAC-SHA1",
            "oauth_timestamp"        to (System.currentTimeMillis() / 1000L).toString(),
            "oauth_nonce"            to UUID.randomUUID().toString().replace("-", ""),
            "oauth_version"          to "1.0"
        ).also { if (callbackUrl != null) it["oauth_callback"] = callbackUrl }

    /**
     * Computes an RFC 5849 HMAC-SHA1 signature.
     * Key = urlEncode(consumerSecret) + "&" + urlEncode(tokenSecret)
     */
    private fun sign(
        method: String,
        url: String,
        params: Map<String, String>,
        tokenSecret: String
    ): String {
        val paramStr  = params.entries
            .sortedBy { urlEncode(it.key) }
            .joinToString("&") { "${urlEncode(it.key)}=${urlEncode(it.value)}" }
        val base      = "${urlEncode(method)}&${urlEncode(url)}&${urlEncode(paramStr)}"
        val key       = "${urlEncode(CONSUMER_SECRET)}&${urlEncode(tokenSecret)}"
        val mac       = Mac.getInstance("HmacSHA1").apply {
            init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        }
        return Base64.getEncoder().encodeToString(mac.doFinal(base.toByteArray(Charsets.UTF_8)))
    }

    private fun httpGet(url: String, params: Map<String, String>): Map<String, String> {
        val fullUrl  = "$url?${params.entries.joinToString("&") { "${urlEncode(it.key)}=${urlEncode(it.value)}" }}"
        val response = URL(fullUrl).openConnection().apply {
            connectTimeout = 15_000; readTimeout = 15_000
        }.getInputStream().bufferedReader().readText()
        return parseQuery(response)
    }

    /**
     * Starts a minimal HTTP/1.1 server on [CALLBACK_PORT] that accepts ONE
     * connection, extracts the query parameters, sends a success page, and
     * counts down [latch].
     */
    private fun startCallbackServer(
        latch: CountDownLatch,
        result: MutableMap<String, String>
    ): ServerSocket {
        val server = ServerSocket(CALLBACK_PORT)
        Thread(null, {
            try {
                server.accept().use { sock ->
                    val requestLine = sock.getInputStream().bufferedReader().readLine() ?: return@use
                    // requestLine: "GET /callback?key=val&... HTTP/1.1"
                    val qStart = requestLine.indexOf('?')
                    val qEnd   = requestLine.lastIndexOf(' ')
                    if (qStart != -1 && qEnd > qStart) {
                        result.putAll(parseQuery(requestLine.substring(qStart + 1, qEnd)))
                    }
                    val html = """
                        <!DOCTYPE html><html><head><title>QuickNotes – Evernote Auth</title>
                        <style>body{font-family:sans-serif;display:flex;justify-content:center;
                        align-items:center;height:100vh;margin:0;background:#1e1e2e;color:#fff}
                        h1{color:#4CAF50}</style></head>
                        <body><div style="text-align:center">
                        <h1>✓ Connected to Evernote!</h1>
                        <p>You can close this window and return to IntelliJ IDEA.</p>
                        </div></body></html>
                    """.trimIndent().toByteArray()
                    val response = ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\n" +
                        "Content-Length: ${html.size}\r\nConnection: close\r\n\r\n").toByteArray()
                    sock.getOutputStream().apply { write(response); write(html); flush() }
                }
            } catch (_: Exception) {
                // Socket closed or connection failed — fall through
            } finally {
                latch.countDown()
            }
        }, "quicknotes-oauth-callback", 0).also { it.isDaemon = true }.start()
        return server
    }

    // ── URL utilities ──────────────────────────────────────────────────────────

    private fun urlEncode(v: String): String =
        URLEncoder.encode(v, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

    private fun urlDecode(v: String): String = URLDecoder.decode(v, "UTF-8")

    private fun parseQuery(query: String): Map<String, String> =
        query.split("&").filter { '=' in it }.associate { pair ->
            val eq = pair.indexOf('=')
            urlDecode(pair.substring(0, eq)) to urlDecode(pair.substring(eq + 1))
        }
}
