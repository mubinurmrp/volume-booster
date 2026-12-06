package com.mubin.volumebooster

import android.net.Uri
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

object Radio {
    private val pool = Executors.newSingleThreadExecutor()
    private val hosts = listOf(
        "https://de1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
        "https://at1.api.radio-browser.info",
        "https://de2.api.radio-browser.info"
    )

    fun search(name: String, country: String, cb: (List<Song>, String?) -> Unit) {
        pool.execute {
            var err: String? = "failed"
            var result: List<Song> = emptyList()
            for (h in hosts) {
                try {
                    var u = h + "/json/stations/search?limit=60&hidebroken=true&order=clickcount&reverse=true"
                    if (name.isNotEmpty()) u += "&name=" + URLEncoder.encode(name, "UTF-8")
                    if (country.isNotEmpty()) u += "&countrycode=" + URLEncoder.encode(country, "UTF-8")
                    val c = URL(u).openConnection() as HttpURLConnection
                    c.connectTimeout = 8000
                    c.readTimeout = 12000
                    c.setRequestProperty("User-Agent", "MubinMusicPlayer/1.0")
                    val text = c.inputStream.bufferedReader().use { it.readText() }
                    c.disconnect()
                    result = parse(text)
                    err = null
                    break
                } catch (e: Exception) {
                }
            }
            cb(result, err)
        }
    }

    private fun parse(text: String): List<Song> {
        val arr = JSONArray(text)
        val out = ArrayList<Song>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            var url = o.optString("url_resolved", "")
            if (url.isEmpty()) url = o.optString("url", "")
            val name = o.optString("name", "").trim()
            if (url.isEmpty() || name.isEmpty() || !seen.add(url)) continue
            val codec = o.optString("codec", "")
            val br = o.optInt("bitrate", 0)
            val cn = o.optString("country", "")
            val info = listOf(cn, codec, if (br > 0) br.toString() + " kbps" else "")
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
            val id = -(Math.abs(url.hashCode().toLong()) + 1L)
            out.add(Song(id, name, if (info.isEmpty()) "Live radio" else info, Uri.parse(url)))
        }
        return out
    }
}
