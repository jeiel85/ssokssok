package com.jeiel85.ssokssok.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What the meadow asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** Someone looks out of a burrow. */
    fun pop()
    /** An animal got its food. */
    fun munch()
    /** The wrong food. */
    fun nope()
    /** The round is over. */
    fun done()
}

/** Small sounds made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var blip: Int? = null
    @Volatile private var crunch: Int? = null
    @Volatile private var low: Int? = null
    @Volatile private var end: Int? = null

    init {
        // Making the waves takes a moment on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            /** A hiss that is the same every time: a number between -1 and 1 for each sample. */
            fun hiss(t: Double) = (sin((t * RATE).toInt() * 12.9898) * 43758.5453).let { it - Math.floor(it) } * 2 - 1
            // Out of the burrow: a short soft note sliding up.
            blip = load("blip-v1", .12) { t -> sin(2 * PI * (420 + 1500 * t) * t) * exp(-22 * t) * (t / .004).coerceAtMost(1.0) * .4 }
            // Munching: two short crunches.
            crunch = load("crunch-v1", .26) { t -> (hiss(t) * exp(-45 * t) + (if (t > .12) hiss(t + 1) * exp(-45 * (t - .12)) else 0.0)) * .42 + sin(2 * PI * 660 * t) * exp(-30 * t) * .2 }
            // The wrong food: two low notes, the second lower.
            low = load("low-v1", .3) { t -> (sin(2 * PI * 220 * t) * exp(-18 * t) + (if (t > .12) sin(2 * PI * 175 * (t - .12)) * exp(-16 * (t - .12)) else 0.0)) * (t / .004).coerceAtMost(1.0) * .42 }
            /** A soft struck note. */
            fun note(t: Double, at: Double, pitch: Double) = if (t < at) 0.0 else (t - at).let { d -> (sin(2 * PI * pitch * d) + .3 * sin(4 * PI * pitch * d)) * exp(-4.5 * d) * (d / .004).coerceAtMost(1.0) }
            end = load("end-v1", 1.7) { t -> (note(t, 0.0, 523.3) + note(t, .15, 659.3) + note(t, .3, 784.0) + note(t, .48, 1046.5)) * .22 }
        }
    }

    override fun pop() = play(blip, .35f)
    override fun munch() = play(crunch, .6f)
    override fun nope() = play(low, .5f)
    override fun done() = play(end, .55f)
    fun release() = pool.release()

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    private fun load(name: String, seconds: Double, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * ((n - i) / 1500.0).coerceAtMost(1.0) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Ssokssok", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050 }
}
