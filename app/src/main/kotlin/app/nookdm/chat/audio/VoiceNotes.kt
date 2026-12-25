package app.nookdm.chat.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import app.nookdm.chat.net.ApiError
import app.nookdm.chat.net.Speech
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The phone's speaker, for one sound at a time. */
interface Speaker {
    /** Starts [file] at [from] milliseconds. False when the phone can't. [done] comes once it has run to its end. */
    fun play(file: File, from: Int, speed: Float, done: () -> Unit): Boolean
    fun at(): Int
    fun speed(speed: Float)
    fun stop()
}

class PhoneSpeaker(context: Context) : Speaker {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val sort = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    /** Music pauses while somebody talks. */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sort).build()
    private var player: MediaPlayer? = null

    @Synchronized
    override fun play(file: File, from: Int, speed: Float, done: () -> Unit): Boolean {
        stop()
        val p = MediaPlayer()
        return try {
            p.setAudioAttributes(sort); p.setDataSource(file.path); p.prepare()
            p.setOnCompletionListener { stop(); done() }
            if (from > 0) p.seekTo(from)
            manager.requestAudioFocus(focus)
            p.start()
            if (speed != 1f) p.playbackParams = PlaybackParams().setSpeed(speed)
            player = p
            true
        } catch (e: Exception) { p.release(); manager.abandonAudioFocusRequest(focus); false }
    }

    @Synchronized override fun at(): Int = runCatching { player?.currentPosition }.getOrNull() ?: 0
    @Synchronized override fun speed(speed: Float) { runCatching { player?.let { it.playbackParams = PlaybackParams().setSpeed(speed) } } }
    @Synchronized override fun stop() { player?.let { it.release(); manager.abandonAudioFocusRequest(focus) }; player = null }
}

enum class Playback { LOADING, PLAYING, PAUSED }

/** The voice note that is on. [at] and [length] are milliseconds. */
data class Playing(val id: String, val phase: Playback, val at: Int = 0, val length: Int = 0)

/** What a voice note turned out to be: how long it is, and how loud each part of it. */
class Clip(val length: Int, val bars: FloatArray)

/**
 * Plays voice notes. A note is only words until you press play. Then Gemini reads it out, and the sound stays in the
 * phone's cache, so hearing it again costs nothing. Android may empty the cache, and then it is made again.
 */
class VoiceNotes(private val speech: Speech, private val dir: File, private val speaker: Speaker, private val scope: CoroutineScope) {
    companion object { const val BARS = 40; private const val ROOM = 60L * 1024 * 1024; val SPEEDS = listOf(1f, 1.5f, 2f) }

    private val _now = MutableStateFlow<Playing?>(null)
    val now: StateFlow<Playing?> = _now.asStateFlow()
    private val _clips = MutableStateFlow<Map<String, Clip>>(emptyMap())
    val clips: StateFlow<Map<String, Clip>> = _clips.asStateFlow()
    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()
    private var job: Job? = null

    /** Plays, pauses or goes on with the note [id]. [fail] gets a sentence for the person when it can't. */
    @Synchronized
    fun toggle(id: String, text: String, voice: String, style: String, fail: (String) -> Unit) {
        val was = _now.value?.takeIf { it.id == id }
        job?.cancel()
        if (was?.phase == Playback.PLAYING) { val at = speaker.at(); speaker.stop(); _now.value = was.copy(phase = Playback.PAUSED, at = at); return }
        speaker.stop()
        // A second tap while it loads takes the first one back.
        if (was?.phase == Playback.LOADING) { _now.value = null; return }
        _now.value = was?.copy(phase = Playback.LOADING) ?: Playing(id, Playback.LOADING)
        job = scope.launch {
            try {
                val file = file(text, voice, style)
                val clip = _clips.value[id] ?: withContext(Dispatchers.IO) { clip(file) }.also { c -> _clips.update { it + (id to c) } }
                val from = was?.at ?: 0
                if (!start(id, file, from, clip.length)) { fail("This phone couldn't play that"); return@launch }
                while (true) { delay(50); val at = speaker.at(); _now.update { if (it?.id == id && it.phase == Playback.PLAYING) it.copy(at = max(it.at, at)) else it } }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { end(id); fail((e as? ApiError)?.message ?: "That voice note couldn't be loaded") }
        }
    }

    @Synchronized
    private fun start(id: String, file: File, from: Int, length: Int): Boolean {
        if (_now.value?.id != id || _now.value?.phase != Playback.LOADING) return true
        if (!speaker.play(file, from, _speed.value) { end(id) }) { _now.value = null; return false }
        _now.value = Playing(id, Playback.PLAYING, from, length)
        return true
    }

    @Synchronized private fun end(id: String) { if (_now.value?.id == id) { job?.cancel(); _now.value = null } }

    @Synchronized fun stop() { job?.cancel(); speaker.stop(); _now.value = null }

    @Synchronized
    fun faster() {
        _speed.value = SPEEDS[(SPEEDS.indexOf(_speed.value) + 1) % SPEEDS.size]
        if (_now.value?.phase == Playback.PLAYING) speaker.speed(_speed.value)
    }

    private suspend fun file(text: String, voice: String, style: String): File = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val name = MessageDigest.getInstance("SHA-256").digest("$voice|$text".toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        val f = File(dir, "$name.wav")
        if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return@withContext f }
        val pcm = speech.say(text, voice, style)
        // Written next to it first, so a half finished file is never played.
        val part = File(dir, "$name.part"); part.writeBytes(wav(pcm)); if (!part.renameTo(f)) throw java.io.IOException("No room")
        trim(); f
    }

    /** Keeps the cache small by letting go of what was heard longest ago. */
    private fun trim() {
        var room = ROOM
        for (f in dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }) { room -= f.length(); if (room < 0) f.delete() }
    }

    fun clear() { stop(); dir.listFiles()?.forEach { it.delete() }; _clips.value = emptyMap() }
}

/** Puts the header in front that makes raw sound a file. */
fun wav(pcm: ByteArray, rate: Int = Speech.RATE): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
    .put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
    .put("data".toByteArray()).putInt(pcm.size).put(pcm).array()

private fun clip(file: File): Clip {
    val b = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    val n = (b.capacity() - 44) / 2
    val loud = FloatArray(VoiceNotes.BARS)
    for (i in 0 until n step 8) { val k = (i.toLong() * loud.size / n).toInt(); loud[k] = max(loud[k], abs(b.getShort(44 + i * 2).toInt()) / 32768f) }
    val top = loud.max().coerceAtLeast(.05f)
    return Clip((n * 1000L / Speech.RATE).toInt(), FloatArray(loud.size) { (loud[it] / top).coerceAtLeast(.1f) })
}
