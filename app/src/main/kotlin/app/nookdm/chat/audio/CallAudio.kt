package app.nookdm.chat.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import app.nookdm.chat.net.LiveSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** The microphone and the speaker of a call. */
interface CallAudio {
    /** False when the phone won't give up its microphone. [loud] is the speaker, otherwise it's the earpiece. Headphones come before both. */
    fun start(loud: Boolean, heard: (ByteArray) -> Unit): Boolean
    fun play(pcm: ByteArray)
    /** Forgets what hasn't been played yet. */
    fun flush()
    /** How many milliseconds of their voice haven't been heard yet. */
    fun left(): Int
    fun loud(on: Boolean)
    /** Whether headphones or a headset are connected. */
    val headset: Boolean
    /** A real phone call is using the microphone. */
    fun taken(): Boolean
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
    private var track: AudioTrack? = null
    /** Bytes that wait in the queue, and frames that were handed to the speaker since it last started. */
    private val waiting = AtomicInteger()
    @Volatile private var written = 0
    private var speaker = false
    private var focus: AudioFocusRequest? = null
    private val main = Handler(Looper.getMainLooper())
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { if (on) route() }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { if (on) route() }
    }
    /** Turns the screen off while the phone is at your ear. */
    private val ear = context.getSystemService(PowerManager::class.java).let { p -> if (p.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) p.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "nook:ear").apply { setReferenceCounted(false) } else null }

    override val headset get() = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADSETS }
    override fun taken() = manager.mode == AudioManager.MODE_IN_CALL
    override fun left(): Int { val t = track ?: return 0; return (waiting.get() / 2 + (written - runCatching { t.playbackHeadPosition }.getOrDefault(written)).coerceAtLeast(0)) * 1000 / LiveSocket.OUT_RATE }

    /** Only called once the person has allowed the microphone. */
    @SuppressLint("MissingPermission")
    override fun start(loud: Boolean, heard: (ByteArray) -> Unit): Boolean {
        if (on || taken()) return false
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
        record = r; track = t; written = 0; waiting.set(0); queue.clear(); on = true
        mode = manager.mode
        // Music stops for the call and goes on afterwards.
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener({ }, main).build().also { manager.requestAudioFocus(it) }
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        speaker = loud; route()
        manager.registerAudioDeviceCallback(devices, main)
        echo = if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
        r.startRecording(); t.play()
        threads = listOf(
            thread(name = "call-mic") { val buf = ByteArray(3200); while (on) { val n = r.read(buf, 0, buf.size); if (n > 0 && on) heard(buf.copyOf(n)) else if (n < 0) break } },
            thread(name = "call-speaker") {
                while (on) {
                    val pcm = queue.poll(50, TimeUnit.MILLISECONDS)
                    // Checked after waiting, so the first words after an interruption aren't thrown away with the old ones.
                    if (drop) { drop = false; t.pause(); t.flush(); written = 0; t.play() }
                    if (pcm == null) continue
                    var at = 0
                    while (on && !drop && at < pcm.size) { val n = t.write(pcm, at, minOf(4800, pcm.size - at)); if (n <= 0) break; at += n; written += n / 2; waiting.addAndGet(-n) }
                    if (at < pcm.size) waiting.addAndGet(at - pcm.size)
                }
                runCatching { t.stop() }; t.release()
            },
        )
        return true
    }

    override fun play(pcm: ByteArray) { if (on) { waiting.addAndGet(pcm.size); queue.offer(pcm) } }
    override fun flush() { while (true) { waiting.addAndGet(-(queue.poll() ?: break).size) }; drop = true }
    override fun loud(on: Boolean) { speaker = on; if (this.on) route() }

    override fun stop() {
        if (!on) return
        on = false; queue.clear()
        runCatching { record?.stop() }
        threads.forEach { it.join(500) }
        echo?.release(); echo = null
        record?.release(); record = null; track = null
        manager.unregisterAudioDeviceCallback(devices)
        if (ear?.isHeld == true) ear.release()
        free()
        // While a real call runs the mode belongs to it.
        if (!taken()) manager.mode = mode
        focus?.let { manager.abandonAudioFocusRequest(it) }; focus = null
    }

    /** Picks where the voice comes out. Asking for the speaker wins over headphones, because that is a tap on a button. */
    @Suppress("DEPRECATION")
    @Synchronized
    private fun route() {
        val worn = headset
        if (Build.VERSION.SDK_INT >= 31) {
            val all = manager.availableCommunicationDevices
            fun of(vararg type: Int) = all.find { it.type in type }
            val to = if (speaker) of(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) else HEADSETS.firstNotNullOfOrNull { of(it) } ?: of(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) ?: of(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            if (to != null) manager.setCommunicationDevice(to)
        } else manager.isSpeakerphoneOn = speaker
        val e = ear ?: return
        if (!speaker && !worn) { if (!e.isHeld) @Suppress("WakelockTimeout") e.acquire() } else if (e.isHeld) e.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    @Suppress("DEPRECATION")
    private fun free() { if (Build.VERSION.SDK_INT >= 31) manager.clearCommunicationDevice() else manager.isSpeakerphoneOn = false }

    private companion object {
        val HEADSETS = listOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID)
    }
}
