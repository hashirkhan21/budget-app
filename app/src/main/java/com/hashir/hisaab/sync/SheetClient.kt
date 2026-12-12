package com.hashir.hisaab.sync

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Talks to the Google Apps Script web app that you deploy on your own Sheet.
 * Apps Script answers a POST with a redirect to where the reply waits, so we follow it by hand.
 */
object SheetClient {
    fun call(url: String, body: JSONObject): JSONObject {
        val first = URL(url).openConnection() as HttpURLConnection
        first.requestMethod = "POST"
        first.instanceFollowRedirects = false
        first.connectTimeout = 20_000
        first.readTimeout = 60_000
        first.doOutput = true
        first.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        first.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = first.responseCode
        val text = if (code in 300..399) {
            val location = first.getHeaderField("Location") ?: throw IOException("Redirect without a location")
            first.disconnect()
            val second = URL(location).openConnection() as HttpURLConnection
            second.connectTimeout = 20_000
            second.readTimeout = 60_000
            try { readBody(second) } finally { second.disconnect() }
        } else {
            try { readBody(first) } finally { first.disconnect() }
        }
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IOException(
                if (text.contains("<html", true)) "The Sheet link didn't return data. Check that the script is deployed with access set to Anyone."
                else "Unexpected reply from the Sheet"
            )
        }
        if (!json.optBoolean("ok", false)) throw IOException(json.optString("error", "The Sheet script reported an error"))
        return json
    }

    private fun readBody(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: throw IOException("HTTP $code"))
        val s = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (code !in 200..299) throw IOException("HTTP $code")
        return s
    }
}
