// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
// Derived from Momiji v1.1.4, com.metallic.chiaki.regist.PsnAuth:
// https://github.com/yazanj082/momiji/blob/v1.1.4/android/app/src/main/java/com/metallic/chiaki/regist/PsnAuth.kt
// Modified for PsRift: registration only, strict redirect/state checks, no stored tokens.
package io.github.brijoe.psrift.stream

import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CancellationException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Sony's official page is opened in a system browser; this object never handles passwords. */
object PsnAuth {
    private const val CLIENT_ID = "ba495a24-818c-472b-b12d-ff231c1b5745"
    private const val CLIENT_SECRET = "mvaiZkRsAsI1IBkY"
    const val REDIRECT_URI = "https://remoteplay.dl.playstation.net/remoteplay/redirect"
    private const val AUTHORIZE_URL = "https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/authorize"
    private const val TOKEN_URL = "https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/token"

    fun newState(): String = Base64.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) }, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun loginUrl(state: String): String = Uri.parse(AUTHORIZE_URL).buildUpon()
        .appendQueryParameter("service_entity", "urn:service-entity:psn")
        .appendQueryParameter("response_type", "code").appendQueryParameter("client_id", CLIENT_ID)
        .appendQueryParameter("redirect_uri", REDIRECT_URI).appendQueryParameter("scope", "psn:clientapp")
        .appendQueryParameter("request_locale", "en_US").appendQueryParameter("ui", "pr")
        .appendQueryParameter("service_logo", "ps").appendQueryParameter("layout_type", "popup")
        .appendQueryParameter("smcid", "remoteplay").appendQueryParameter("prompt", "always")
        .appendQueryParameter("PlatformPrivacyWs1", "minimal").appendQueryParameter("state", state).build().toString()

    fun codeFromRedirect(text: String, pendingState: String): String? {
        if (text.length > 8192 || pendingState.isEmpty() || pendingState.length > 512
            || text.any { it.isISOControl() } || pendingState.any { it.isISOControl() }) return null
        return try {
            val uri = Uri.parse(text.trim())
            if (uri.scheme != "https" || uri.host != "remoteplay.dl.playstation.net" || uri.encodedPath != "/remoteplay/redirect"
                || uri.port != -1 || uri.userInfo != null || uri.fragment != null) return null
            if (uri.queryParameterNames.any { it in setOf("error", "error_code", "error_description", "access_token", "refresh_token", "id_token") }) return null
            val states = uri.getQueryParameters("state")
            val codes = uri.getQueryParameters("code")
            if (states.size != 1 || codes.size != 1 || !MessageDigest.isEqual(states[0].toByteArray(Charsets.UTF_8), pendingState.toByteArray(Charsets.UTF_8))) return null
            codes[0].takeIf { it.isNotBlank() && it.length <= 4096 && it.none { c -> c.isISOControl() || c.isWhitespace() } }
        } catch (_: Exception) { null }
    }

    /** A caller-owned cancellation handle; never stores an authorization code or response. */
    class RequestCancellation {
        private val cancelled = AtomicBoolean(false)
        private val active = AtomicReference<HttpURLConnection?>()
        fun cancel() {
            cancelled.set(true)
            try { active.getAndSet(null)?.disconnect() } catch (_: RuntimeException) { }
        }
        fun isCancelled(): Boolean = cancelled.get()
        internal fun attach(connection: HttpURLConnection) {
            checkActive()
            check(active.compareAndSet(null, connection))
            if (cancelled.get()) { active.compareAndSet(connection, null); connection.disconnect(); checkActive() }
        }
        internal fun detach(connection: HttpURLConnection) { active.compareAndSet(connection, null) }
        internal fun checkActive() {
            if (cancelled.get() || Thread.currentThread().isInterrupted) throw CancellationException("Sign-in cancelled")
        }
    }
    private val deadlines = ScheduledThreadPoolExecutor(1) { task -> Thread(task, "PsRiftAuthDeadline").apply { isDaemon = true } }.apply { removeOnCancelPolicy = true }

    /** Existing API remains blocking; use the overload to cancel network work from an Activity. */
    fun fetchAccountId(code: String): String = fetchAccountId(code, RequestCancellation())

    fun fetchAccountId(code: String, cancellation: RequestCancellation): String {
        require(code.isNotBlank() && code.length <= 4096 && code.none { it.isISOControl() || it.isWhitespace() })
        cancellation.checkActive()
        // Bounds the whole two-request exchange even if a peer slowly trickles response bytes.
        val timeout = deadlines.schedule({ cancellation.cancel() }, 30000, TimeUnit.MILLISECONDS)
        try { return fetchAccountIdInternal(code, cancellation) }
        finally { timeout.cancel(false) }
    }
    private fun fetchAccountIdInternal(code: String, cancellation: RequestCancellation): String {
        val body = "grant_type=authorization_code&code=${URLEncoder.encode(code, "UTF-8")}&redirect_uri=${URLEncoder.encode(REDIRECT_URI, "UTF-8")}"
        val tokenRequest = open(TOKEN_URL)
        tokenRequest.requestMethod = "POST"
        tokenRequest.doOutput = true
        tokenRequest.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val tokenBytes = body.toByteArray(Charsets.UTF_8)
        val tokenResponse = try {
            cancellation.attach(tokenRequest)
            tokenRequest.outputStream.use { cancellation.checkActive(); it.write(tokenBytes) }
            readResponse(tokenRequest, cancellation)
        } finally { tokenBytes.fill(0); cancellation.detach(tokenRequest); tokenRequest.disconnect() }
        var token: String? = null
        try {
            token = JSONObject(tokenResponse).getString("access_token")
            require(token.isNotBlank() && token.length <= 16384 && token.none { it.isISOControl() })
            cancellation.checkActive()
            // The upstream Remote Play introspection endpoint includes the token in its path.
            // Do not log request URLs, exceptions or network diagnostics for this operation.
            val request = open("$TOKEN_URL/${URLEncoder.encode(token, "UTF-8")}")
            val response = try {
                cancellation.attach(request)
                readResponse(request, cancellation)
            } finally { cancellation.detach(request); request.disconnect() }
            val info = JSONObject(response)
            cancellation.checkActive()
            val userId = BigInteger(info.get("user_id").toString())
            require(userId.signum() >= 0 && userId.bitLength() <= 64)
            val accountBytes = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(userId.toLong()).array()
            return try { Base64.encodeToString(accountBytes, Base64.NO_WRAP) } finally { accountBytes.fill(0) }
        } finally { token = null }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15000
        readTimeout = 15000
        instanceFollowRedirects = false
        useCaches = false
        setRequestProperty("Authorization", "Basic " + Base64.encodeToString("$CLIENT_ID:$CLIENT_SECRET".toByteArray(), Base64.NO_WRAP))
        setRequestProperty("Cache-Control", "no-store")
    }
    private fun readResponse(request: HttpURLConnection, cancellation: RequestCancellation): String = try {
        cancellation.checkActive()
        if (request.responseCode !in 200..299) throw IllegalStateException("Sony sign-in unavailable")
        request.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val text = StringBuilder()
            val buffer = CharArray(2048)
            try {
                while (true) {
                    cancellation.checkActive()
                    val count = reader.read(buffer)
                    if (count == -1) break
                    if (text.length + count > 65536) throw IllegalStateException("Invalid sign-in response")
                    text.append(buffer, 0, count)
                }
                cancellation.checkActive()
                text.toString()
            } finally { buffer.fill('\u0000') }
        }
    } finally { request.disconnect() }
}
