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
        "telegram" to mapOf("send" to listOf(s(900.0, 1500.0, 0.0, .07, .035)), "receive" to listOf(s(1318.0, 1318.0, 0.0, .1, .045), s(1760.0, 1760.0, .07, .2, .035)), "notif" to listOf(s(1318.0, 1318.0, 0.0, .16, .055), s(1975.0, 1975.0, .11, .34, .045))),
        "signal" to mapOf("send" to listOf(s(500.0, 500.0, 0.0, .045, .04)), "receive" to listOf(s(392.0, 392.0, 0.0, .11, .06), s(523.0, 523.0, .1, .16, .05)), "notif" to listOf(s(392.0, 392.0, 0.0, .12, .07), s(523.0, 523.0, .12, .12, .07), s(392.0, 392.0, .24, .24, .06))),
    )

    /** What a phone does in each theme while it rings, and how long one round of it takes. The gaps are part of it. */
    private val calls = mapOf(
        "discord" to mapOf(
            "ring" to (listOf(587.0, 880.0, 740.0, 880.0, 587.0, 880.0, 988.0, 880.0).mapIndexed { i, f -> t(f, i * .17, .2, .06) } to 2.6),
            "ringback" to (listOf(440.0, 554.0, 659.0, 554.0).mapIndexed { i, f -> t(f, i * .2, .26, .035) } to 2.4),
            "join" to (listOf(s(480.0, 480.0, 0.0, .09, .06), s(720.0, 720.0, .09, .16, .06)) to 0.0), "hangup" to (listOf(s(620.0, 620.0, 0.0, .09, .06), s(400.0, 400.0, .09, .18, .06)) to 0.0),
        ),
        "signal" to mapOf(
            "ring" to (listOf(523.0, 659.0, 784.0, 659.0, 523.0).mapIndexed { i, f -> s(f, f, i * .24, .5, .06) } to 2.8),
            "ringback" to (listOf(s(425.0, 425.0, 0.0, 1.6, .04), s(480.0, 480.0, 0.0, 1.6, .025)) to 4.2), "hangup" to (listOf(s(425.0, 425.0, 0.0, .16, .05), s(425.0, 425.0, .24, .16, .05), s(425.0, 425.0, .48, .16, .05)) to 0.0),
        ),
        "telegram" to mapOf(
            "ring" to (listOf(988.0, 1318.0, 1175.0, 1568.0, 1318.0, 988.0).mapIndexed { i, f -> s(f, f, i * .2, .42, .045) } to 2.5),
            "ringback" to (listOf(s(440.0, 440.0, 0.0, 1.1, .04)) to 3.4), "join" to (listOf(s(880.0, 1320.0, 0.0, .14, .04)) to 0.0), "hangup" to (listOf(s(660.0, 440.0, 0.0, .3, .05)) to 0.0),
        ),
    )
    /** The length of one round of [kind] in seconds, 0 for a sound that plays once. */
    fun round(theme: String, kind: String): Double = calls[theme]?.get(kind)?.second ?: 0.0

    fun notes(theme: String, kind: String): List<Note> = themes[theme]?.get(kind) ?: calls[theme]?.get(kind)?.first ?: common[kind] ?: emptyList()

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

    private var loop: AudioTrack? = null

    /** Rings until [stopLoop]. Your own phone ringing follows the silent switch, waiting for them to pick up doesn't. */
    @Synchronized
    fun loop(theme: String, kind: String, vibrate: Boolean) {
        stopLoop()
        val mine = kind == "ring"; val attributes = AudioAttributes.Builder().setUsage(if (mine) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        if (mine && vibrate && audio.ringerMode != AudioManager.RINGER_MODE_SILENT) runCatching { @Suppress("DEPRECATION") vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 1300), 0), attributes) }
        if (mine && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        try {
            val pcm = SoundPack.render(SoundPack.notes(theme, kind)).copyOf((SoundPack.round(theme, kind) * SoundPack.RATE).toInt())
            loop = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SoundPack.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build().apply { write(pcm, 0, pcm.size); setLoopPoints(0, pcm.size, -1); play() }
        } catch (e: Exception) { Log.w("Nook", "No ringing", e) }
    }
    @Synchronized
    fun stopLoop() { runCatching { vibrator.cancel() }; loop?.let { runCatching { it.pause(); it.release() } }; loop = null }

    fun buzz(ms: Long) { runCatching { vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } }
}
