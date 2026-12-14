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
        val link = SheetLink.clean(url)
        return try {
            post(link, body)
        } catch (e: NotFound) {
            // Google sometimes answers 404 once and then works, so try one more time before giving up.
            Thread.sleep(2_000)
            post(link, body)
        }
    }

    private class NotFound(message: String) : IOException(message)

    private fun post(url: String, body: JSONObject): JSONObject {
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
            val second = URL(first.url, location).openConnection() as HttpURLConnection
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
        if (code !in 200..299) {
            val host = c.url.host
            if (code == 404) throw NotFound(
                if (host == "script.google.com") "HTTP 404 from script.google.com: Google has no web app at this link. " +
                    "Copy the Web app URL again from Deploy > Manage deployments."
                else "HTTP 404 from $host, after the script answered. Try again in a minute."
            )
            throw IOException("HTTP $code from $host")
        }
        return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
