package app.nookdm.chat.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import app.nookdm.chat.net.LiveSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The microphone and the speaker of a call. */
interface CallAudio {
    /** False when the phone won't give up its microphone. */
    fun start(heard: (ByteArray) -> Unit): Boolean
    fun play(pcm: ByteArray)
    /** Forgets what hasn't been played yet. */
    fun flush()
    fun stop()
}

/** On a real phone. It sounds like a call, so Android takes the speaker's own voice out of the microphone. */
class PhoneAudio(context: Context) : CallAudio {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var on = false
    @Volatile private var drop = false
    private var record: AudioRecord? = null
    private var echo: AcousticEchoCanceler? = null
    private var mode = AudioManager.MODE_NORMAL
    private var threads = listOf<Thread>()

    /** Only called once the person has allowed the microphone. */
    @SuppressLint("MissingPermission")
    override fun start(heard: (ByteArray) -> Unit): Boolean {
        val min = AudioRecord.getMinBufferSize(LiveSocket.IN_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = runCatching { AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, LiveSocket.IN_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400)) }.getOrNull()
        if (r == null || r.state != AudioRecord.STATE_INITIALIZED) { r?.release(); return false }
        val t = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(LiveSocket.OUT_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(LiveSocket.OUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 9600))
                .setTransferMode(AudioTrack.MODE_STREAM).build()
        }.getOrNull() ?: run { r.release(); return false }
        record = r; on = true
        mode = manager.mode
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        speaker(true)
        echo = if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
        r.startRecording(); t.play()
        threads = listOf(
            thread(name = "call-mic") { val buf = ByteArray(3200); while (on) { val n = r.read(buf, 0, buf.size); if (n > 0 && on) heard(buf.copyOf(n)) else if (n < 0) break } },
            thread(name = "call-speaker") {
                while (on) {
                    val pcm = queue.poll(50, TimeUnit.MILLISECONDS)
                    // Checked after waiting, so the first words after an interruption aren't thrown away with the old ones.
                    if (drop) { drop = false; t.pause(); t.flush(); t.play() }
                    if (pcm == null) continue
                    var at = 0
                    while (on && !drop && at < pcm.size) { val n = t.write(pcm, at, minOf(4800, pcm.size - at)); if (n <= 0) break; at += n }
                }
                runCatching { t.stop() }; t.release()
            },
        )
        return true
    }

    override fun play(pcm: ByteArray) { if (on) queue.offer(pcm) }
    override fun flush() { queue.clear(); drop = true }

    override fun stop() {
        if (!on) return
        on = false; queue.clear()
        runCatching { record?.stop() }
        threads.forEach { it.join(500) }
        echo?.release(); echo = null
        record?.release(); record = null
        speaker(false)
        manager.mode = mode
    }

    @Suppress("DEPRECATION")
    private fun speaker(loud: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) {
            if (!loud) manager.clearCommunicationDevice()
            else manager.availableCommunicationDevices.let { all -> all.find { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES } ?: all.find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } }?.let { manager.setCommunicationDevice(it) }
        } else manager.isSpeakerphoneOn = loud && !manager.isWiredHeadsetOn && !manager.isBluetoothScoOn
    }
}
