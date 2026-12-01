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
        p("Normal", 0, 0, 0, 0, 0, 0, 0),
        p("Flat", 0, 0, 0, 0, 0, 0, 0),
        p("Bass", 8, 6, 3, 0, 0, 600, 0),
        p("Super Bass", 10, 8, 2, 0, 0, 900, 0),
        p("Electronic Bass", 8, 6, 0, 3, 4, 700, 300),
        p("Flow Bass", 7, 5, 4, 0, -1, 500, 200),
        p("Deep", 8, 5, -2, -4, -5, 700, 0),
        p("Treble Boost", 0, 0, 0, 5, 8, 0, 0),
        p("Vocal Boost", -3, 0, 5, 5, 1, 0, 0),
        p("Electronic", 5, 3, -2, 4, 5, 300, 300),
        p("Dance", 7, 4, 0, 3, 4, 500, 400),
        p("Party", 7, 3, 0, 4, 7, 600, 600),
        p("DJ", 6, 3, 0, 4, 6, 500, 500),
        p("Hip Hop", 6, 4, 1, 2, 3, 600, 200),
        p("R&B", 5, 7, 2, -2, 3, 400, 200),
        p("Rock", 5, 3, -3, 3, 6, 300, 200),
        p("Heavy Metal", 6, 2, -1, 5, 4, 300, 200),
        p("Pop", -2, 3, 5, 3, -2, 200, 200),
        p("Jazz", 3, 2, -2, 2, 5, 0, 200),
        p("Classical", 4, 3, -2, 3, 4, 0, 300),
        p("Acoustic", 4, 2, 2, 3, 3, 0, 200),
        p("Folk", 2, 0, 2, 3, 1, 0, 0),
        p("Head Phones", 3, 5, 2, -1, 3, 300, 600),
        p("Studio", 2, 1, 1, 2, 3, 100, 300),
        p("Night Mode", 2, 1, 0, -2, -4, 0, 0)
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
