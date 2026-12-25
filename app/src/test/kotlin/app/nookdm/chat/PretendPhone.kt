package app.nookdm.chat

import app.nookdm.chat.audio.CallAudio
import java.util.concurrent.CopyOnWriteArrayList

/** A phone without a microphone. Tests talk into [mic] and look at what came out. */
class PretendPhone : CallAudio {
    val played = CopyOnWriteArrayList<ByteArray>()
    @Volatile var flushed = 0; @Volatile var stopped = 0; @Volatile var mic: ((ByteArray) -> Unit)? = null; @Volatile var works = true; @Volatile var speaker = false; @Volatile var real = false; @Volatile var rest = 0
    override fun start(loud: Boolean, heard: (ByteArray) -> Unit): Boolean { speaker = loud; mic = heard; return works }
    override fun play(pcm: ByteArray) { played += pcm }
    override fun flush() { flushed++ }
    override fun left() = rest
    override fun loud(on: Boolean) { speaker = on }
    override val headset = false
    override fun taken() = real
    override fun stop() { stopped++ }
}
