package com.oraik.brv

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.AtomicFile
import android.util.LruCache
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

enum class GlassLayout(val label: String) {
    CONDENSED("Condensed"), SERIF("Editorial Serif")
}

enum class GlassWallpaperMode(val label: String) {
    FIXED("Fixed"), TIME("Time of day"), ALBUM("Album colours");

    fun scene(selected: Int, hour: Int): Int = if (this == TIME) {
        when (hour) {
            in 5..8 -> 1
            in 9..16 -> 0
            in 17..19 -> 2
            else -> 3
        }
    } else selected
}

data class GlassStyle(
    val layout: GlassLayout = GlassLayout.CONDENSED,
    val wallpaper: Int = 0,
    val depth: Boolean = true,
    val clockSize: Int = 100,
    val showCar: Boolean = true,
    val wallpaperMode: GlassWallpaperMode = GlassWallpaperMode.FIXED
) {
    companion object {
        fun read(prefs: SharedPreferences) = GlassStyle(
            if (prefs.getBoolean("glassSerif", false)) GlassLayout.SERIF else GlassLayout.CONDENSED,
            prefs.getInt("glassWallpaper", 0).coerceIn(-1, 3),
            prefs.getBoolean("glassDepth", true),
            prefs.getInt("glassClockSize", 100).coerceIn(80, 110),
            prefs.getBoolean("glassShowCar", true),
            GlassWallpaperMode.entries.firstOrNull { it.name == prefs.getString("glassWallpaperMode", null) }
                ?: GlassWallpaperMode.FIXED
        )
    }
}

class ThemePack(private val pictures: List<ByteArray>, private val accents: List<Int>) {
    val wallpapers = listOf("Alpine Twilight", "Misty Pine Dawn", "Coastal Sunset", "Arctic Aurora")
    private val cache = LruCache<Int, Bitmap>(2)

    fun accent(index: Int): Int = accents.getOrElse(index) { accents.first() }

    fun wallpaper(index: Int): Bitmap? {
        val bytes = pictures.getOrNull(index) ?: return null
        cache.get(index)?.let { return it }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { cache.put(index, it) }
    }

    fun thumbnail(index: Int): Bitmap? {
        val bytes = pictures.getOrNull(index) ?: return null
        return BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize = 2 })
    }
}

/** Version 1 accepts a fixed manifest and four bounded JPEGs. The archive is never extracted. */
class ThemePackStore(context: Context) {
    private val disk = AtomicFile(File(context.filesDir, "brv-glass.brvtheme"))

    fun load(): ThemePack? = runCatching { disk.openRead().use { parse(it.readBounded(MAX_PACK), false) } }.getOrNull()

    fun install(source: InputStream): ThemePack {
        val archive = source.readBounded(MAX_PACK)
        val pack = parse(archive, true)
        val output = disk.startWrite()
        try {
            output.write(archive)
            disk.finishWrite(output)
        } catch (error: Exception) {
            disk.failWrite(output)
            throw error
        }
        return pack
    }

    fun remove() {
        disk.delete()
        check(!disk.baseFile.exists())
    }

    private fun parse(archive: ByteArray, verifyDecode: Boolean): ThemePack {
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(!entry.isDirectory && entry.name in ENTRIES && entry.name !in files) { "Invalid theme contents" }
                files[entry.name] = zip.readBounded(if (entry.name == MANIFEST) 8192 else MAX_WALLPAPER)
                zip.closeEntry()
            }
        }
        require(files.keys == ENTRIES) { "Incomplete theme pack" }
        val manifest = JSONObject(files.getValue(MANIFEST).toString(Charsets.UTF_8))
        require(manifest.optString("id") == "brv.glass" && manifest.optInt("version") == 1) { "Unsupported theme version" }
        val layouts = manifest.getJSONArray("layouts")
        require(layouts.length() == 2 && layouts.getString(0) == "condensed" && layouts.getString(1) == "serif")
        val colors = manifest.getJSONArray("accents")
        require(colors.length() == WALLPAPERS.size)
        val accents = WALLPAPERS.indices.map { index ->
            val color = colors.getString(index)
            require(COLOR.matches(color))
            Color.parseColor(color)
        }
        val pictures = WALLPAPERS.map { name ->
            files.getValue(name).also { data ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                require(bounds.outMimeType == "image/jpeg" && bounds.outWidth in 640..1600 && bounds.outHeight in 350..1000)
                if (verifyDecode) {
                    val frame = BitmapFactory.decodeByteArray(data, 0, data.size)
                    require(frame != null) { "Unreadable wallpaper" }
                    frame.recycle()
                }
            }
        }
        return ThemePack(pictures, accents)
    }

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) return bytes.toByteArray()
            require(bytes.size() + count <= limit) { "Theme file is too large" }
            bytes.write(buffer, 0, count)
        }
    }

    companion object {
        private const val MANIFEST = "theme.json"
        private const val MAX_PACK = 3 * 1024 * 1024
        private const val MAX_WALLPAPER = 640 * 1024
        private val WALLPAPERS = listOf("alpine.jpg", "pine.jpg", "coast.jpg", "aurora.jpg")
        private val ENTRIES = (WALLPAPERS + MANIFEST).toSet()
        private val COLOR = Regex("#[0-9A-Fa-f]{6}")
    }
}
