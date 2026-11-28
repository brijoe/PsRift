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
        if (text.length > 8192 || pendingState.isEmpty()) return null
        return try {
            val uri = Uri.parse(text.trim())
            if (uri.scheme != "https" || uri.host != "remoteplay.dl.playstation.net" || uri.encodedPath != "/remoteplay/redirect"
                || uri.port != -1 || uri.userInfo != null || uri.fragment != null) return null
            val states = uri.getQueryParameters("state")
            val codes = uri.getQueryParameters("code")
            if (states.size != 1 || codes.size != 1 || !MessageDigest.isEqual(states[0].toByteArray(Charsets.UTF_8), pendingState.toByteArray(Charsets.UTF_8))) return null
            codes[0].takeIf { it.isNotBlank() && it.length <= 4096 }
        } catch (_: Exception) { null }
    }

    /** Blocking. The only value returned is eight-byte AccountID in Base64, not tokens. */
    fun fetchAccountId(code: String): String {
        val body = "grant_type=authorization_code&code=${URLEncoder.encode(code, "UTF-8")}&redirect_uri=${URLEncoder.encode(REDIRECT_URI, "UTF-8")}"
        val tokenRequest = open(TOKEN_URL)
        tokenRequest.requestMethod = "POST"
        tokenRequest.doOutput = true
        tokenRequest.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val tokenBytes = body.toByteArray(Charsets.UTF_8)
        val tokenResponse = try {
            tokenRequest.outputStream.use { it.write(tokenBytes) }
            readResponse(tokenRequest)
        } finally { tokenBytes.fill(0); tokenRequest.disconnect() }
        var token: String? = null
        try {
            token = JSONObject(tokenResponse).getString("access_token")
            // The upstream Remote Play introspection endpoint includes the token in its path.
            // Do not log request URLs, exceptions or network diagnostics for this operation.
            val request = open("$TOKEN_URL/${URLEncoder.encode(token, "UTF-8")}")
            val info = JSONObject(readResponse(request))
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
    private fun readResponse(request: HttpURLConnection): String = try {
        if (request.responseCode !in 200..299) throw IllegalStateException("Sony sign-in unavailable")
        request.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val text = StringBuilder()
            val buffer = CharArray(2048)
            while (true) {
                val count = reader.read(buffer)
                if (count == -1) break
                if (text.length + count > 65536) throw IllegalStateException("Invalid sign-in response")
                text.append(buffer, 0, count)
            }
            buffer.fill('\u0000')
            text.toString()
        }
    } finally { request.disconnect() }
}
