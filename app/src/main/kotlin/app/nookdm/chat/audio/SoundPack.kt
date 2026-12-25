package app.nookdm.chat.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class Wave { SINE, TRIANGLE, SQUARE, NOISE }

/** One tone: it slides from [from] to [to] Hz, starts at [at] and lasts [length] seconds. */
class Note(val wave: Wave, val from: Double, val to: Double, val at: Double, val length: Double, val volume: Double)

/** Every sound is worked out here as plain samples. There are no audio files in the app. */
object SoundPack {
    const val RATE = 44100
    private fun s(f: Double, t: Double, at: Double, l: Double, v: Double) = Note(Wave.SINE, f, t, at, l, v)
    private fun t(f: Double, at: Double, l: Double, v: Double) = Note(Wave.TRIANGLE, f, f, at, l, v)
    private fun n(f: Double, t: Double, l: Double, v: Double) = Note(Wave.NOISE, f, t, 0.0, l, v)

    private val common = mapOf(
        "react" to listOf(s(880.0, 1320.0, 0.0, .09, .05)), "tick" to listOf(s(1500.0, 1500.0, 0.0, .025, .025)),
        "claim" to listOf(s(523.0, 523.0, 0.0, .1, .05), s(659.0, 659.0, .08, .1, .05), s(784.0, 784.0, .16, .24, .05)),
    )
    private val themes = mapOf(
        "discord" to mapOf("send" to listOf(s(420.0, 620.0, 0.0, .06, .045)), "receive" to listOf(s(740.0, 520.0, 0.0, .07, .06)), "notif" to listOf(t(587.0, 0.0, .09, .07), t(880.0, .09, .2, .07))),
        "whatsapp" to mapOf("send" to listOf(n(2600.0, 900.0, .05, .09), s(1100.0, 700.0, 0.0, .045, .035)), "receive" to listOf(s(620.0, 980.0, 0.0, .07, .055)), "notif" to listOf(s(1046.0, 1046.0, 0.0, .07, .06), s(1318.0, 1318.0, .1, .07, .06), s(1568.0, 1568.0, .2, .16, .055))),
        "telegram" to mapOf("send" to listOf(s(900.0, 1500.0, 0.0, .07, .035)), "receive" to listOf(s(1318.0, 1318.0, 0.0, .1, .045), s(1760.0, 1760.0, .07, .2, .035)), "notif" to listOf(s(1318.0, 1318.0, 0.0, .16, .055), s(1975.0, 1975.0, .11, .34, .045))),
        "signal" to mapOf("send" to listOf(s(500.0, 500.0, 0.0, .045, .04)), "receive" to listOf(s(392.0, 392.0, 0.0, .11, .06), s(523.0, 523.0, .1, .16, .05)), "notif" to listOf(s(392.0, 392.0, 0.0, .12, .07), s(523.0, 523.0, .12, .12, .07), s(392.0, 392.0, .24, .24, .06))),
        "imessage" to mapOf("send" to listOf(n(500.0, 4200.0, .24, .08), s(320.0, 1250.0, 0.0, .19, .035)), "receive" to listOf(s(990.0, 990.0, 0.0, .08, .05), s(1320.0, 1320.0, .06, .2, .04)), "notif" to listOf(t(1174.0, 0.0, .1, .06), t(1568.0, .1, .1, .06), t(1174.0, .2, .26, .05))),
        "slack" to mapOf("send" to listOf(Note(Wave.SQUARE, 330.0, 330.0, 0.0, .03, .02)), "receive" to listOf(t(700.0, 0.0, .045, .07), t(940.0, .07, .06, .06)), "notif" to listOf(t(660.0, 0.0, .05, .08), t(880.0, .08, .05, .08), t(1100.0, .2, .1, .07))),
        "lantern" to mapOf("send" to listOf(n(700.0, 300.0, .2, .07), s(220.0, 330.0, 0.0, .22, .04)), "receive" to listOf(s(440.0, 440.0, 0.0, .5, .045), s(660.0, 660.0, .04, .6, .03)), "notif" to listOf(s(330.0, 330.0, 0.0, .7, .055), s(495.0, 495.0, .12, .8, .045), s(660.0, 660.0, .26, .9, .035))),
    )

    fun notes(theme: String, kind: String): List<Note> = themes[theme]?.get(kind) ?: common[kind] ?: emptyList()

    /** Mixes the notes into 16 bit mono samples, each with a quick attack and an exponential fade. */
    fun render(notes: List<Note>): ShortArray {
        val out = DoubleArray(((notes.maxOfOrNull { it.at + it.length } ?: 0.0) * RATE).toInt() + RATE / 50)
        for (note in notes) {
            val start = (note.at * RATE).toInt()
            val count = (note.length * RATE).toInt()
            val attack = min(.012, note.length / 3)
            val slide = ln(note.to / note.from)
            var phase = 0.0
            var low = 0.0
            var band = 0.0
            for (i in 0 until count) {
                val x = i.toDouble() / count
                val sec = i.toDouble() / RATE
                val hz = note.from * exp(slide * x)
                phase += hz / RATE
                val p = phase - phase.toLong()
                val v = when (note.wave) {
                    Wave.SINE -> sin(2 * PI * p)
                    Wave.TRIANGLE -> 1 - 4 * abs(p - .5)
                    Wave.SQUARE -> if (p < .5) 1.0 else -1.0
                    // White noise through a band-pass filter that follows the slide.
                    Wave.NOISE -> { val f = 2 * sin(PI * min(hz, RATE / 6.0) / RATE); val high = Random.nextDouble(-1.0, 1.0) - low - band / 1.2; band += f * high; low += f * band; band }
                }
                val env = if (sec < attack) sec / attack else exp(-7.0 * (sec - attack) / max(.001, note.length - attack))
                if (start + i < out.size) out[start + i] += v * env * note.volume
            }
        }
        // The volumes are written for a quiet room next to a speaker, so everything is lifted by the same amount.
        return ShortArray(out.size) { (out[it] * 5.0).coerceIn(-1.0, 1.0).times(Short.MAX_VALUE).toInt().toShort() }
    }
}

class SoundPlayer(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val cache = ConcurrentHashMap<String, ShortArray>()
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "nook-sound").apply { isDaemon = true } }
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") (app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)

    fun play(theme: String, kind: String) {
        // The silent switch and vibrate mode count here too.
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        worker.execute {
            try {
                val pcm = cache.getOrPut("$theme/$kind") { SoundPack.render(SoundPack.notes(theme, kind)) }
                if (pcm.isEmpty()) return@execute
                val usage = if (kind == "notif") AudioAttributes.USAGE_NOTIFICATION else AudioAttributes.USAGE_ASSISTANCE_SONIFICATION
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SoundPack.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(pcm.size * 1000L / SoundPack.RATE + 60)
                track.release()
            } catch (e: Exception) { Log.w("Nook", "No sound", e) }
        }
    }

    fun buzz(ms: Long) { runCatching { vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } }
}
