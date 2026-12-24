package com.mattlabs.planlab.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import org.json.JSONObject

/** Reads and writes JSON files in Matt's private GeneralStorage repo, with the key he pasted. */
class GitHub(private val token: String) {
    class HttpError(val code: Int, msg: String) : IOException("GitHub $code: $msg")

    private fun call(path: String, method: String = "GET", body: String? = null, raw: Boolean = false): String {
        val c = URL("https://api.github.com/repos/$REPO/$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.useCaches = false
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", if (raw) "application/vnd.github.raw+json" else "application/vnd.github+json")
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        c.setRequestProperty("User-Agent", "HealthCoach-Android")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        c.disconnect()
        if (code !in 200..299) throw HttpError(code, text.take(200))
        return text
    }

    /** A JSON file with its sha (for a later write), or null when it doesn't exist. */
    fun json(path: String): Pair<JSONObject, String>? = try {
        val o = JSONObject(call("contents/$DIR/$path"))
        // Over 1 MB, GitHub leaves the content out and it has to be asked for on its own.
        val text = if (o.optString("encoding") == "base64") String(Base64.getMimeDecoder().decode(o.getString("content")), Charsets.UTF_8)
        else call("contents/$DIR/$path", raw = true)
        JSONObject(text) to o.getString("sha")
    } catch (e: HttpError) { if (e.code == 404) null else throw e }

    /** Writes a file on main. */
    fun put(path: String, text: String, sha: String?, message: String) {
        val body = JSONObject().put("message", message).put("content", Base64.getEncoder().encodeToString(text.toByteArray()))
        if (sha != null) body.put("sha", sha)
        call("contents/$DIR/$path", "PUT", body.toString())
    }

    companion object {
        const val REPO = "mreindl118-boop/GeneralStorage"
        /** Still planLAB's folder: the saved history and the scripts that read it live there. */
        const val DIR = "projects/planlab"
        const val KEY_URL = "https://github.com/settings/personal-access-tokens/new?name=Health%20Coach&description=Health%20Coach%20on%20my%20phone&target_name=mreindl118-boop&expires_in=none&contents=write"
    }
}
