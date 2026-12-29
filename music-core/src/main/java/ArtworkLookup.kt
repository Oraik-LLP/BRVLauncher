package com.oraik.brv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class ArtworkLookup {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val cache = LruCache<String, Bitmap>(12)
    private val misses = LruCache<String, Long>(40)
    @Volatile private var generation = 0
    private var pending: Runnable? = null
    private var wanted = ""
    private var lastRequest = 0L

    fun request(title: String?, artist: String?, result: (Bitmap?) -> Unit) {
        val song = title?.trim()?.take(160).orEmpty()
        val performer = artist.orEmpty().substringBefore(',').substringBefore(" feat.").trim().take(120)
        val key = normalize(song) + "|" + normalize(performer)
        if (wanted == key) return
        cancel()
        wanted = key
        val id = generation
        if (song.isBlank() || performer.isBlank()) return
        cache.get(key)?.let { result(it); return }
        if ((misses.get(key) ?: 0) > SystemClock.elapsedRealtime()) return
        val task = Runnable {
            executor.execute {
                if (generation != id) return@execute
                val art = runCatching { find(song,performer) }.getOrNull()
                main.post {
                    if (art != null) cache.put(key,art)
                    else misses.put(key,SystemClock.elapsedRealtime()+180_000)
                    if (generation == id) result(art)
                }
            }
        }
        pending = task
        main.postDelayed(task,800)
    }

    fun cancel() {
        generation++
        pending?.let(main::removeCallbacks)
        pending = null
        wanted = ""
    }
    fun close() { cancel(); executor.shutdownNow() }

    private fun normalize(value: String) = value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"),"")
    private fun fetch(url: String, limit: Int): ByteArray {
        val request = URL(url).openConnection() as HttpURLConnection
        request.connectTimeout = 4500
        request.readTimeout = 4500
        request.setRequestProperty("User-Agent","BRVHome/0.3 (https://github.com/Oraik-LLP/BRVLauncher)")
        try {
            return request.inputStream.use { input ->
                val data = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    if (data.size()+size > limit) error("Artwork response was too large")
                    data.write(buffer,0,size)
                }
                data.toByteArray()
            }
        } finally { request.disconnect() }
    }

    private fun find(title: String, artist: String): Bitmap? {
        val delay = 1100 - (SystemClock.elapsedRealtime()-lastRequest)
        if (delay > 0) Thread.sleep(delay)
        lastRequest = SystemClock.elapsedRealtime()
        val query = "recording:\"${title.replace("\""," ")}\" AND artist:\"${artist.replace("\""," ")}\""
        val json = JSONObject(fetch("https://musicbrainz.org/ws/2/recording/?fmt=json&limit=6&query="+Uri.encode(query),524288).decodeToString())
        val items = json.optJSONArray("recordings") ?: return null
        val candidates = linkedSetOf<String>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (normalize(item.optString("title")) != normalize(title)) continue
            val credits = item.optJSONArray("artist-credit") ?: continue
            if ((0 until credits.length()).none {
                    val credit = credits.optJSONObject(it)
                    normalize(credit?.optString("name").orEmpty())==normalize(artist) ||
                        normalize(credit?.optJSONObject("artist")?.optString("name").orEmpty())==normalize(artist)
                }) continue
            val releases = item.optJSONArray("releases") ?: continue
            for (j in 0 until minOf(releases.length(),4)) {
                val group = releases.optJSONObject(j)?.optJSONObject("release-group")?.optString("id").orEmpty()
                if (group.matches(Regex("[0-9a-f-]{36}"))) candidates.add(group)
            }
        }
        for (id in candidates.take(3)) {
            val bytes = runCatching { fetch("https://coverartarchive.org/release-group/$id/front-250",750000) }.getOrNull() ?: continue
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.let { return it }
        }
        return null
    }
}
