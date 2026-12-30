package com.oraik.brv.bt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Dashboard-style transport keys with a single angled underline. */
class TransportKey(context: Context, private val direction: Int,
                   private val ink: Int, private val accent: Int) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val triangle = Path().apply {
        moveTo(-7f, -10f)
        lineTo(9f, 0f)
        lineTo(-7f, 10f)
        close()
    }
    var playing = false
        set(value) {
            field = value
            contentDescription = if (value) "Pause" else "Play"
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        canvas.translate(width / 2f, height / 2f - 3f)
        val scale = minOf(width / 68f, height / 50f)
        canvas.scale(scale, scale)
        brush.color = accent
        brush.strokeWidth = 1.4f
        canvas.drawLine(-27f, 18f, 18f, 18f, brush)
        canvas.drawLine(18f, 18f, 26f, 2f, brush)
        brush.color = if (isPressed) accent else ink
        if (direction == 0 && playing) {
            canvas.drawRect(-7f, -10f, -2f, 10f, brush)
            canvas.drawRect(2f, -10f, 7f, 10f, brush)
        } else {
            if (direction < 0) canvas.scale(-1f, 1f)
            canvas.drawPath(triangle, brush)
            if (direction != 0) canvas.drawRect(9f, -10f, 12f, 10f, brush)
        }
    }
}
