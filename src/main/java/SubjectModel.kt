package com.oraik.vinylz

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/** The compact U²-Net model ships with the app. Only its input is resized to 320px. */
class SubjectModel(private val context: Context) : Segmenter {
    private val side = 320
    private val area = side * side

    override fun alpha(source: Bitmap): Bitmap? {
        val input = prepare(source)
        val env = OrtEnvironment.getEnvironment()
        val bytes = context.assets.open("u2netp.onnx").use { it.readBytes() }
        val output = FloatArray(area)
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            env.createSession(bytes, options).use { session ->
                val shape = longArrayOf(1, 3, side.toLong(), side.toLong())
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
                    session.run(mapOf(session.inputNames.first() to tensor), setOf(session.outputNames.first())).use {
                        (it[0] as OnnxTensor).floatBuffer.get(output)
                    }
                }
            }
        }
        val low = output.minOrNull() ?: return null
        val high = output.maxOrNull() ?: return null
        if (high < .35f || high - low < .24f) return null
        val alpha = IntArray(area)
        var solid = 0
        var uncertain = 0
        for (i in output.indices) {
            val p = (output[i] - low) / (high - low)
            if (p > .55f) solid++
            if (p > .22f && p < .78f) uncertain++
            val t = ((p - .18f) / .64f).coerceIn(0f, 1f)
            alpha[i] = (255 * t*t * (3 - 2*t)).toInt() shl 24
        }
        if (!Rules.validMask(solid, uncertain, area)) return null
        val mask = Bitmap.createBitmap(alpha,side,side,Bitmap.Config.ARGB_8888)
        val scale = min(1f, 1024f / max(source.width,source.height))
        return Bitmap.createScaledBitmap(mask, max(1,(source.width*scale).toInt()),
            max(1,(source.height*scale).toInt()), true)
    }

    private fun prepare(source: Bitmap): FloatArray {
        val image = Bitmap.createScaledBitmap(source,side,side,true)
        val pixels = IntArray(area)
        image.getPixels(pixels,0,side,0,0,side,side)
        var peak = 1
        for (pixel in pixels) peak = maxOf(peak, maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)))
        val scale = 1f / peak
        val chw = FloatArray(3 * area)
        for (i in pixels.indices) {
            val pixel = pixels[i]
            chw[i] = (Color.red(pixel) * scale - .485f) / .229f
            chw[area+i] = (Color.green(pixel) * scale - .456f) / .224f
            chw[2*area+i] = (Color.blue(pixel) * scale - .406f) / .225f
        }
        return chw
    }
}
