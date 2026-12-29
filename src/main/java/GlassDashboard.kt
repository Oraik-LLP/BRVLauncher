package com.oraik.brv

import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min

private class GlassGeometry(editorial: Boolean) {
    val clockX = if (editorial) 138f else 57f
    val clockY = if (editorial) 274f else 337f
    val car = if (editorial) RectF(398f, 269f, 1058f, 599f) else RectF(93f, 298f, 823f, 663f)
    val weather = if (editorial) RectF(563f, 541f, 758f, 645f) else RectF(802f, 143f, 1060f, 247f)
    val player = if (editorial) RectF(43f, 514f, 540f, 645f) else RectF(802f, 260f, 1060f, 427f)
    val rail = RectF(1080f, 25f, 1180f, 650f)
    val shortcuts = List(5) { i -> RectF(1084f, 38f + i * 120f, 1176f, 154f + i * 120f) }
    val buttons = List(3) { i ->
        val x = if (editorial) 355f + i * 65f else player.left + 47f + i * 82f
        val y = if (editorial) player.centerY() else player.bottom - 42f
        RectF(x - 32f, y - 33f, x + 32f, y + 33f)
    }
}

/** Draws the installed theme, and the same complete composition inside its editor. */
class GlassDashboard(private val home: Home, private val dashboard: Dashboard) {
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shape = Path()
    private val crop = RectF()
    private val carBounds = RectF()
    private val carArtwork by lazy {
        home.assets.open("glass-brv.webp").use { BitmapFactory.decodeStream(it) }
    }
    private val clockBounds = Rect()
    private val screen = RectF(0f, 0f, 1200f, 675f)
    private val layouts = mapOf(GlassLayout.CONDENSED to GlassGeometry(false), GlassLayout.SERIF to GlassGeometry(true))
    private val labelFace = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val serif = Typeface.create("serif", Typeface.NORMAL)
    private val date = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
    private val shortcuts = intArrayOf(0, 1, 3, 5, 4)
    private val headlightX = floatArrayOf(.67f, .94f)
    private val white = 0xfffbf9fc.toInt()
    private val secondary = 0xffdae1ed.toInt()
    private val veil = LinearGradient(0f, 0f, 0f, 675f, intArrayOf(0x44071020, 0x0b071020, 0x99070c13.toInt()),
        floatArrayOf(0f, .53f, 1f), Shader.TileMode.CLAMP)
    private val lamp = RadialGradient(0f, 0f, 36f, intArrayOf(0xfffff2cd.toInt(), 0x50fff0bd, 0x00f4bd70),
        floatArrayOf(0f, .32f, 1f), Shader.TileMode.CLAMP)
    private val clock24 = SimpleDateFormat("HH:mm",Locale.getDefault())
    private val clock12 = SimpleDateFormat("hh:mm",Locale.getDefault())
    private val period = SimpleDateFormat("a",Locale.getDefault())
    private var timeBucket = Long.MIN_VALUE
    private var timeText = ""
    private var dateText = ""
    private val localClock = Calendar.getInstance()
    private var localHour = 0
    private var skyTint: Int? = null
    private var skyWash: LinearGradient? = null

    fun draw(canvas: Canvas, width: Int, height: Int, pack: ThemePack, style: GlassStyle,
             preview: Boolean = false, wallpaperPreview: Bitmap? = null) {
        val g = layouts.getValue(style.layout)
        val now = System.currentTimeMillis()
        if (timeBucket != now / 60_000) {
            timeBucket = now / 60_000
            val is24Hour = DateFormat.is24HourFormat(home)
            val timezone = TimeZone.getDefault()
            val format = if (is24Hour) clock24 else clock12
            format.timeZone = timezone
            date.timeZone = timezone
            period.timeZone = timezone
            val instant = Date(now)
            localClock.timeZone = timezone
            localClock.timeInMillis = now
            localHour = localClock.get(Calendar.HOUR_OF_DAY)
            timeText = format.format(instant)
            dateText = date.format(instant) + if (is24Hour) "" else "  ·  "+period.format(instant)
        }
        val wallpaper = style.wallpaperMode.scene(style.wallpaper, localHour)
        val albumTone = home.music.albumTone.takeIf {
            style.wallpaperMode == GlassWallpaperMode.ALBUM && home.music.playing
        }
        val accent = albumTone ?: pack.accent(wallpaper)
        val original = wallpaper == -1
        val custom = if (original) dashboard.photo else null
        val background = custom ?: if (original) currentScene() else wallpaperPreview ?: pack.wallpaper(wallpaper)
        canvas.save()
        if (preview) {
            val scale = min(width / 1200f, height / 675f)
            canvas.translate((width - 1200f * scale) / 2f, (height - 675f * scale) / 2f)
            canvas.scale(scale, scale)
        } else canvas.scale(width / 1200f, height / 675f)
        canvas.clipRect(screen)
        canvas.drawColor(0xff141d2b.toInt())
        background?.let {
            setCrop(it, screen, if (custom != null) home.prefs.getInt("zoom",100) / 100f else 1f,
                if (custom != null) home.prefs.getInt("panX",0) / 100f else 0f,
                if (custom != null) home.prefs.getInt("panY",0) / 100f else 0f)
            paint(white)
            canvas.drawBitmap(it, null, crop, ink)
        }
        paint(white)
        ink.shader = veil
        canvas.drawRect(screen, ink)
        ink.shader = null
        if (albumTone != null) drawAlbumSky(canvas, albumTone)
        prepareClock(style)
        val clockTop = g.clockY + clockBounds.top
        val clockBottom = g.clockY + clockBounds.bottom
        val mask = if (custom != null && style.depth) dashboard.front else null
        val coversDigits = mask != null && blocksClock(mask, g, clockTop, clockBottom)
        val carOverlap = clockBottom - g.car.top
        val carKeepsClockReadable = !style.showCar || carOverlap < (clockBottom - clockTop) * .23f
        val behind = style.depth && carKeepsClockReadable && !coversDigits
        if (behind) drawClock(canvas, g, style, accent)
        if (mask != null) {
            paint(white)
            canvas.drawBitmap(mask, null, crop, ink)
        }
        if (style.showCar) drawCar(canvas, g)
        if (!behind) drawClock(canvas, g, style, accent)
        text(canvas, dateText, g.clockX + 4, if (style.layout == GlassLayout.SERIF) 94f else 96f,
            23f, white)
        drawWeather(canvas, g.weather, accent)
        drawMedia(canvas, g, style, accent)
        drawRail(canvas, g, accent)
        canvas.restore()
    }

    private fun currentScene(): Bitmap? {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val scene = when (val chosen = home.prefs.getInt("scene", 0)) {
            4 -> when (hour) { in 5..8 -> 1; in 9..16 -> 3; in 17..19 -> 0; else -> 2 }
            else -> chosen
        }
        return dashboard.scenes.getOrNull(scene - 1) ?: dashboard.sky
    }

    private fun drawAlbumSky(canvas: Canvas, color: Int) {
        if (skyTint != color) {
            skyTint = color
            val rgb = color and 0x00ffffff
            skyWash = LinearGradient(0f, 0f, 0f, 350f,
                intArrayOf(rgb or 0x78000000, rgb or 0x40000000, rgb),
                floatArrayOf(0f, .48f, 1f), Shader.TileMode.CLAMP)
        }
        paint(white)
        ink.shader = skyWash
        canvas.drawRect(0f, 0f, screen.right, 350f, ink)
        ink.shader = null
    }

    private fun paint(color: Int) {
        ink.shader = null
        ink.clearShadowLayer()
        ink.style = Paint.Style.FILL
        ink.color = color
    }

    private fun setCrop(bitmap: Bitmap, bounds: RectF, zoom: Float = 1f, panX: Float = 0f, panY: Float = 0f) {
        val scale = max(bounds.width() / bitmap.width, bounds.height() / bitmap.height) * zoom
        val x = bounds.left + (bounds.width() - bitmap.width * scale) * (1f + panX) / 2f
        val y = bounds.top + (bounds.height() - bitmap.height * scale) * (1f + panY) / 2f
        crop.set(x, y, x + bitmap.width * scale, y + bitmap.height * scale)
    }

    private fun prepareClock(style: GlassStyle) {
        ink.textAlign = Paint.Align.LEFT
        ink.typeface = if (style.layout == GlassLayout.SERIF) serif else home.clockFonts.get(2)
        ink.textSize = (if (style.layout == GlassLayout.SERIF) 232f else 292f) * style.clockSize / 100f
        ink.textScaleX = if (style.layout == GlassLayout.CONDENSED) .82f else 1f
        val measured = ink.measureText(timeText)
        val maxWidth = if (style.layout == GlassLayout.SERIF) 655f else 702f
        if (measured > maxWidth) ink.textScaleX *= maxWidth / measured
        ink.getTextBounds(timeText, 0, timeText.length, clockBounds)
    }

    private fun blocksClock(mask: Bitmap, g: GlassGeometry, top: Float, bottom: Float): Boolean {
        for (column in 1..12) for (row in 1..3) {
            val px = g.clockX + clockBounds.left + clockBounds.width() * (column / 13f)
            val py = top + (bottom - top) * (row / 4f)
            val x = ((px - crop.left) / crop.width() * mask.width).toInt()
            val y = ((py - crop.top) / crop.height() * mask.height).toInt()
            if (x in 0 until mask.width && y in 0 until mask.height && Color.alpha(mask.getPixel(x, y)) > 112) return true
        }
        return false
    }

    private fun drawClock(c: Canvas, g: GlassGeometry, style: GlassStyle, accent: Int) {
        prepareClock(style)
        paint(white)
        val top = g.clockY + clockBounds.top
        ink.setShadowLayer(13f, 0f, 3f, 0x9906111d.toInt())
        ink.shader = LinearGradient(0f, top, 0f, g.clockY,
            Color.WHITE, (accent and 0x00ffffff) or 0xd8000000.toInt(), Shader.TileMode.CLAMP)
        c.drawText(timeText, g.clockX, g.clockY, ink)
        paint(0x76ffffff)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 1.25f
        c.drawText(timeText, g.clockX, g.clockY, ink)
        ink.style = Paint.Style.FILL
        ink.textScaleX = 1f
    }

    private fun drawCar(c: Canvas, g: GlassGeometry) {
        val bitmap = carArtwork ?: return
        val slot = g.car
        val scale = min(slot.width() / bitmap.width, slot.height() / bitmap.height)
        val halfWidth = bitmap.width * scale / 2f
        val b = carBounds
        b.set(slot.centerX() - halfWidth, slot.bottom - bitmap.height * scale,
            slot.centerX() + halfWidth, slot.bottom)
        paint(0x80050912.toInt())
        c.drawOval(b.left + b.width() * .075f, b.bottom - 32f, b.right - 12f, b.bottom - 2f, ink)
        paint(white)
        c.drawBitmap(bitmap, null, b, ink)
        if (home.prefs.getBoolean("lights", false)) {
            for (x in headlightX) {
                c.save()
                c.translate(b.left + b.width() * x, b.top + b.height() * .485f)
                ink.shader = lamp
                c.drawCircle(0f, 0f, 36f, ink)
                c.restore()
            }
            ink.shader = null
        }
    }

    private fun surface(c: Canvas, b: RectF, radius: Float, accent: Int, alpha: Int) {
        paint(Color.rgb(18, 25, 36))
        ink.alpha = alpha
        c.drawRoundRect(b, radius, radius, ink)
        ink.shader = LinearGradient(b.left, b.top, b.left, b.bottom,
            (accent and 0x00ffffff) or 0x26000000, 0x00ffffff, Shader.TileMode.CLAMP)
        ink.alpha = 255
        c.drawRoundRect(b, radius, radius, ink)
        paint(0x43ffffff)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 1.4f
        c.drawRoundRect(b, radius, radius, ink)
        ink.style = Paint.Style.FILL
    }

    private fun drawWeather(c: Canvas, b: RectF, accent: Int) {
        surface(c, b, 20f, accent, 175)
        val prefs = home.prefs
        val temperature = prefs.getString("temp", null)
            ?.takeIf { System.currentTimeMillis() - prefs.getLong("at",0L) < 7_200_000 }
        if (temperature != null) {
            text(c, temperature, b.left + 21f, b.top + 50f, 37f, white)
            text(c, prefs.getString("city", "Weather").orEmpty(), b.left + 22f, b.top + 77f, 18f, secondary,
                maxWidth = b.width() - 46f)
            val x = b.right - 43f
            val y = b.top + 40f
            val code = prefs.getInt("code",0)
            paint(if (code <= 2) 0xffffd394.toInt() else 0xffcfe2f2.toInt())
            c.drawCircle(x + 5f, y - 5f, if (code <= 2) 12f else 9f, ink)
            if (code > 0) {
                paint(0xffdce8f4.toInt())
                c.drawOval(x-21f,y-1f,x+11f,y+15f,ink)
                c.drawCircle(x-7f,y+1f,9f,ink)
            }
        } else {
            text(c, "Weather", b.left + 20f, b.top + 44f, 25f, white)
            val missing = if (prefs.getString("city", "").isNullOrBlank()) "Set location" else "Unavailable"
            text(c, missing, b.left + 20f, b.top + 73f, 18f, secondary)
        }
    }

    private fun drawMedia(c: Canvas, g: GlassGeometry, style: GlassStyle, accent: Int) {
        val media = home.music
        val b = g.player
        val wide = style.layout == GlassLayout.SERIF
        surface(c, b, 20f, accent, 188)
        val art = media.artwork
        var x = b.left + 20f
        val titleY = b.top + if (wide) 52f else 43f
        if (art != null) {
            val side = if (wide) 61f else 44f
            val picture = RectF(x, titleY - 26f, x + side, titleY - 26f + side)
            setCrop(art, picture)
            paint(white)
            c.save()
            shape.rewind()
            shape.addRoundRect(picture,8f,8f,Path.Direction.CW)
            c.clipPath(shape)
            c.drawBitmap(art, null, crop, ink)
            c.restore()
            x += side + 12f
        }
        val titleRight = if (wide) g.buttons.first().left - 8f else b.right - 17f
        val title = media.title ?: "Bluetooth audio"
        val subtitle = media.artist ?: if (media.playing) "Playing" else if (media.title != null) "Paused" else media.source
        text(c, title, x, titleY, if (wide) 25f else 23f, white, maxWidth = titleRight - x)
        text(c, subtitle, x, titleY + 28f, 17f, secondary, maxWidth = titleRight - x)
        val duration = media.duration
        val position = media.position
        if (duration > 0 && position >= 0) {
            val left = b.left + 20f
            val right = if (wide) titleRight else b.right - 20f
            val y = if (wide) b.bottom - 18f else b.bottom - 79f
            paint(0x50ffffff)
            c.drawRoundRect(left,y,right,y+3f,2f,2f,ink)
            paint(accent)
            c.drawRoundRect(left,y,left+(right-left)*(position.toFloat()/duration).coerceIn(0f,1f),y+3f,2f,2f,ink)
        }
        for ((index, hit) in g.buttons.withIndex()) {
            val cx = hit.centerX()
            val cy = hit.centerY()
            if (index == 1) {
                paint((accent and 0x00ffffff) or 0x50000000)
                c.drawCircle(cx,cy,26f,ink)
                paint(0x80ffffff.toInt())
                ink.style = Paint.Style.STROKE
                ink.strokeWidth = 1.2f
                c.drawCircle(cx,cy,26f,ink)
            }
            paint(white)
            if (index == 1 && media.playing) {
                c.drawRoundRect(cx-8f,cy-10f,cx-2f,cy+10f,2f,2f,ink)
                c.drawRoundRect(cx+2f,cy-10f,cx+8f,cy+10f,2f,2f,ink)
            } else {
                val direction = if (index == 0) -1 else 1
                shape.rewind()
                shape.moveTo(cx-7f*direction,cy-10f)
                shape.lineTo(cx+10f*direction,cy)
                shape.lineTo(cx-7f*direction,cy+10f)
                shape.close()
                c.drawPath(shape,ink)
                if (index != 1) c.drawRect(cx+11f*direction-1.5f,cy-10f,cx+11f*direction+1.5f,cy+10f,ink)
            }
        }
    }

    private fun drawRail(c: Canvas, g: GlassGeometry, accent: Int) {
        surface(c,g.rail,33f,accent,172)
        for ((index,b) in g.shortcuts.withIndex()) {
            val x = b.centerX()
            val y = b.centerY() - 12f
            if (index == 4) {
                paint((accent and 0x00ffffff) or 0x45000000)
                c.drawRoundRect(x-31f,y-26f,x+31f,y+26f,15f,15f,ink)
            }
            icon(c,index,x,y)
            text(c,home.label(shortcuts[index]),x,b.centerY()+32f,15.5f,white,true,82f)
        }
    }

    private fun icon(c: Canvas, index: Int, x: Float, y: Float) {
        paint(white)
        ink.strokeWidth = 2.2f
        ink.strokeCap = Paint.Cap.ROUND
        ink.strokeJoin = Paint.Join.ROUND
        ink.style = Paint.Style.STROKE
        when (index) {
            0 -> {
                c.drawCircle(x,y,11f,ink)
                c.drawCircle(x,y,4f,ink)
                for (a in 0..7) {
                    c.save()
                    c.rotate(a*45f,x,y)
                    c.drawLine(x,y-16f,x,y-11f,ink)
                    c.restore()
                }
            }
            1 -> {
                shape.rewind()
                shape.moveTo(x-11f,y+12f)
                shape.lineTo(x+3f,y-14f)
                shape.lineTo(x+12f,y+12f)
                shape.lineTo(x+1f,y+6f)
                shape.close()
                c.drawPath(shape,ink)
            }
            2 -> {
                c.drawRoundRect(x-14f,y-8f,x+14f,y+10f,4f,4f,ink)
                c.drawLine(x-10f,y-9f,x+7f,y-16f,ink)
                c.drawCircle(x-6f,y+1f,3.5f,ink)
                c.drawLine(x+1f,y-1f,x+8f,y-1f,ink)
                c.drawLine(x+1f,y+4f,x+8f,y+4f,ink)
            }
            3 -> {
                c.drawRoundRect(x-14f,y-9f,x+14f,y+9f,4f,4f,ink)
                c.drawLine(x-4f,y+14f,x+4f,y+14f,ink)
                c.drawLine(x,y-5f,x,y+4f,ink)
                c.drawLine(x,y-5f,x+5f,y,ink)
                c.drawLine(x,y-5f,x-5f,y,ink)
            }
            4 -> for (dx in intArrayOf(-7,7)) for (dy in intArrayOf(-7,7)) {
                c.drawRoundRect(x+dx-4f,y+dy-4f,x+dx+4f,y+dy+4f,2f,2f,ink)
            }
        }
        ink.style = Paint.Style.FILL
    }

    private fun text(c: Canvas, value: String, x: Float, baseline: Float, size: Float, color: Int,
                     centered: Boolean = false, maxWidth: Float = 620f) {
        paint(color)
        ink.typeface = labelFace
        ink.textScaleX = 1f
        ink.textSize = size
        ink.textAlign = if (centered) Paint.Align.CENTER else Paint.Align.LEFT
        c.drawText(TextUtils.ellipsize(value,ink,maxWidth,TextUtils.TruncateAt.END).toString(),x,baseline,ink)
    }

    fun tap(x: Float, y: Float, style: GlassStyle) {
        val g = layouts.getValue(style.layout)
        val shortcut = g.shortcuts.indexOfFirst { it.contains(x,y) }
        val button = g.buttons.indexOfFirst { it.contains(x,y) }
        when {
            shortcut >= 0 -> home.launch(shortcuts[shortcut])
            button >= 0 -> home.music.press(button - 1)
            g.weather.contains(x,y) -> home.city()
            g.player.contains(x,y) -> dashboard.page(1)
            style.showCar && g.car.contains(x,y) -> home.toggle("lights")
            y < 390f && x < 780f -> dashboard.page(2)
        }
    }
}
