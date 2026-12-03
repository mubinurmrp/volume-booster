package com.mubin.volumebooster

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer

data class Preset(val name: String, val bands: FloatArray, val bass: Int, val virt: Int)

object Presets {
    private fun p(n: String, a: Int, b: Int, c: Int, d: Int, e: Int, bass: Int, virt: Int) =
        Preset(n, floatArrayOf(a / 10f, b / 10f, c / 10f, d / 10f, e / 10f), bass, virt)

    val all = listOf(
        p("Realme Clear", -1, -2, 1, 2, 1, 150, 250),
        p("Realme Rich", 1, -1, 1, 2, 2, 300, 350),
        p("Studio Reference", 1, 0, 0, 1, 2, 100, 150),
        p("Earphone Pro", 3, 1, -1, 2, 3, 300, 400),
        p("Deep Bass Pro", 4, 1, -1, 0, 1, 450, 200),
        p("Crystal Vocal", -1, -1, 2, 3, 2, 0, 200),
        p("Concert Hall", 2, 1, 0, 2, 3, 200, 700),
        p("Night Smooth", 2, 1, 0, -2, -3, 150, 200)
    )

    fun resample(src: FloatArray, n: Int): FloatArray {
        if (n <= 1) return FloatArray(1) { src[0] }
        return FloatArray(n) { i ->
            val pos = i * (src.size - 1).toFloat() / (n - 1)
            val lo = pos.toInt().coerceAtMost(src.size - 1)
            val hi = (lo + 1).coerceAtMost(src.size - 1)
            val f = pos - lo
            src[lo] * (1 - f) + src[hi] * f
        }
    }
}

object AudioEngine {
    private var inited = false
    private var loud: LoudnessEnhancer? = null
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    var supported = true
    var bandCount = 5
    var minLevel: Short = -1500
    var maxLevel: Short = 1500
    var freqs = IntArray(5)

    fun init() {
        if (inited) return
        inited = true
        try { loud = LoudnessEnhancer(0) } catch (ex: Exception) { supported = false }
        try {
            val e = Equalizer(0, 0)
            eq = e
            bandCount = e.numberOfBands.toInt()
            minLevel = e.bandLevelRange[0]
            maxLevel = e.bandLevelRange[1]
            freqs = IntArray(bandCount) { e.getCenterFreq(it.toShort()) / 1000 }
        } catch (ex: Exception) { freqs = IntArray(bandCount) }
        try { bass = BassBoost(0, 0) } catch (ex: Exception) {}
        try { virt = Virtualizer(0, 0) } catch (ex: Exception) {}
    }

    fun setBoostDb(db: Float) {
        try {
            loud?.setTargetGain((db * 100).toInt())
            loud?.enabled = db > 0f
        } catch (ex: Exception) {}
    }

    fun setEqEnabled(on: Boolean) {
        try { eq?.enabled = on } catch (ex: Exception) {}
    }

    fun setBand(i: Int, f: Float) {
        try {
            val range = if (f >= 0) maxLevel.toInt() else -minLevel.toInt()
            eq?.setBandLevel(i.toShort(), (f * range).toInt().toShort())
        } catch (ex: Exception) {}
    }

    fun setBass(s: Int) {
        try {
            bass?.setStrength(s.toShort())
            bass?.enabled = s > 0
        } catch (ex: Exception) {}
    }

    fun setVirt(s: Int) {
        try {
            virt?.setStrength(s.toShort())
            virt?.enabled = s > 0
        } catch (ex: Exception) {}
    }
}
