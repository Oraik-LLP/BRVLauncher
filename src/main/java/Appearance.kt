package com.oraik.brv

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.RectF

enum class HomeLayout { SPLIT, RAIL, TILES }

data class DriveTheme(
    val name: String,
    val summary: String,
    val background: Int,
    val panel: Int,
    val accent: Int,
    val radius: Float,
    val font: Int,
    val layout: HomeLayout = HomeLayout.SPLIT
) {
    companion object {
        private fun color(rgb: Int) = (0xff000000 or rgb.toLong()).toInt()
        val choices = listOf(
            DriveTheme("BR-V Signature","Burgundy and graphite",color(0x131117),color(0x28232b),color(0xffa69b),22f,0),
            DriveTheme("Flux Glass","Frosted panels and a luminous clock",color(0x131628),color(0x2a3453),color(0xc4c9ff),30f,5),
            DriveTheme("Millennium","2000s hi-fi with amber trim",color(0x1d1510),color(0x322016),color(0xffbc70),8f,4),
            DriveTheme("Holo","Electric blue and square edges",color(0x101619),color(0x1b292f),color(0x69dfff),3f,3),
            DriveTheme("Stock Android","Quiet surfaces and mint accents",color(0x141c1a),color(0x24332e),color(0xaadcca),28f,1),
            DriveTheme("Drive Rail","Driver-side shortcuts and split widgets",color(0x111a23),color(0x20303f),color(0xa7d8fa),19f,2,HomeLayout.RAIL),
            DriveTheme("Pod Tiles","Rounded shortcuts and a wide dashboard",color(0x211925),color(0x35273b),color(0xffb7de),30f,1,HomeLayout.TILES)
        )
    }
}

class ClockFonts(private val context: Context) {
    val names = listOf("System bold","System light","Barlow Condensed","Space Mono","Audiowide","Outfit")
    private val cache = mutableMapOf<Int, Typeface>()

    fun get(index: Int): Typeface = cache.getOrPut(index) {
        when (index) {
            0 -> Typeface.DEFAULT_BOLD
            1 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            else -> {
                val file = arrayOf("Barlow","SpaceMono","Audiowide","Outfit").getOrNull(index-2)
                if (file == null) Typeface.DEFAULT_BOLD else runCatching {
                    Typeface.createFromAsset(context.assets, "clock-fonts/$file.ttf")
                }.getOrDefault(Typeface.DEFAULT_BOLD)
            }
        }
    }
}

data class HomeGeometry(
    val scene: RectF,
    val player: RectF,
    val projection: RectF,
    val palette: RectF,
    val dock: List<RectF>
) {
    companion object {
        fun forLayout(layout: HomeLayout): HomeGeometry {
            val rail = layout == HomeLayout.RAIL
            val tiles = layout == HomeLayout.TILES
            val dock = List(5) { index ->
                when {
                    rail -> RectF(1092f, index*135f+8, 1192f, (index+1)*135f-8)
                    tiles -> RectF(index*240f+12,550f,(index+1)*240f-12,665f)
                    else -> RectF(index*240f,535f,(index+1)*240f,675f)
                }
            }
            val left = if (rail) 606f else if (tiles) 695f else 680f
            val right = if (rail) 1077f else 1189f
            val bottom = if (rail) 675f else 535f
            val playerLeft = left + 8
            val controlsY = if (rail) 552f else 425f
            val split = playerLeft + (right-playerLeft)*.54f
            val playerHeight = if (rail) (right-playerLeft)*400f/502f else controlsY-24
            val playerTop = if (rail) (controlsY-playerHeight)/2 else 12f
            return HomeGeometry(
                RectF(0f,0f,left,bottom),
                RectF(playerLeft,playerTop,right,playerTop+playerHeight),
                RectF(playerLeft,controlsY,split-5,bottom-16),
                RectF(split+5,controlsY,right,bottom-16),
                dock
            )
        }
    }
}
