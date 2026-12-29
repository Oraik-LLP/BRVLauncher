package com.oraik.brv

import android.Manifest
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.sqrt

class AudioMotion(private val host: Home) {
    private var capture: Visualizer? = null
    val bands = FloatArray(16)
    private var lastPeakAt = 0L
    private var attempts = false
    val hasSignal get() = lastPeakAt > 0 && SystemClock.uptimeMillis()-lastPeakAt < 850

    /** Android provides FFT magnitudes from the output mix. No audio is saved or sent. */
    fun update(enabled: Boolean) {
        if (!enabled || host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (capture != null || attempts) stop()
            return
        }
        if (attempts) return
        attempts = true
        var effect: Visualizer? = null
        try {
            effect = Visualizer(0)
            effect.captureSize = 512.coerceIn(Visualizer.getCaptureSizeRange().first(),Visualizer.getCaptureSizeRange().last())
            check(effect.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer, data: ByteArray, rate: Int) = Unit
                override fun onFftDataCapture(v: Visualizer, fft: ByteArray, rate: Int) {
                    if (v !== capture) return
                    var peak = 0f
                    for (i in bands.indices) {
                        val start = 1+i+i*i/5
                        val end = (start+2+i/2).coerceAtMost(fft.size/2)
                        var value = 0f
                        for (bin in start until end) {
                            value = maxOf(value, hypot(fft[bin*2].toFloat(),fft[bin*2+1].toFloat()))
                        }
                        val scaled = sqrt((value/78f).coerceIn(0f,1f))
                        bands[i] = maxOf(scaled,bands[i]*.70f)
                        peak = maxOf(peak,value)
                    }
                    if (peak > 3f) lastPeakAt = SystemClock.uptimeMillis()
                }
            }, minOf(Visualizer.getMaxCaptureRate(),20000),false,true) == Visualizer.SUCCESS)
            capture = effect
            check(effect.setEnabled(true) == Visualizer.SUCCESS)
        } catch (_: Exception) {
            capture = null
            runCatching { effect?.release() }
        }
    }

    fun stop() {
        val effect = capture
        capture = null
        runCatching { effect?.setEnabled(false) }
        runCatching { effect?.release() }
        attempts = false
        lastPeakAt = 0
        bands.fill(0f)
    }
}
