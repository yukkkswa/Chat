package app.nookdm.chat

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import app.nookdm.chat.engine.Calls
import app.nookdm.chat.engine.recapNote
import app.nookdm.chat.engine.recapYear
import app.nookdm.chat.net.Cinema
import app.nookdm.chat.engine.Leash
import app.nookdm.chat.engine.Life
import app.nookdm.chat.engine.Line
import app.nookdm.chat.engine.Recap
import app.nookdm.chat.engine.Sleep
import app.nookdm.chat.engine.Stage
import app.nookdm.chat.engine.Talk
import app.nookdm.chat.engine.tier
import app.nookdm.chat.work.CallService
import android.app.Application
import android.content.Context
import android.os.Build
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import app.nookdm.chat.audio.CallAudio
import app.nookdm.chat.audio.PhoneAudio
import app.nookdm.chat.audio.PhoneSpeaker
import app.nookdm.chat.audio.SoundPlayer
import app.nookdm.chat.audio.Speaker
import app.nookdm.chat.audio.VoiceNotes
import app.nookdm.chat.backup.BackupStore
import app.nookdm.chat.backup.WebImport
import app.nookdm.chat.data.AuthRepository
import app.nookdm.chat.data.Backup
import app.nookdm.chat.data.LocalAuthRepository
import app.nookdm.chat.data.MediaFiles
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.NookDatabase
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.PrefsStore
import app.nookdm.chat.data.Repo
import app.nookdm.chat.engine.ChatEngine
import app.nookdm.chat.engine.Emoji
import app.nookdm.chat.engine.Signals
import app.nookdm.chat.engine.Social
import app.nookdm.chat.engine.Stories
import app.nookdm.chat.engine.World
import app.nookdm.chat.engine.voiceFor
import app.nookdm.chat.engine.voiceStyle
import app.nookdm.chat.net.Gemini
import app.nookdm.chat.net.Hosts
import app.nookdm.chat.net.Http
import app.nookdm.chat.net.Klipy
import app.nookdm.chat.net.Photos
import app.nookdm.chat.net.Reels
import app.nookdm.chat.net.Speech
import app.nookdm.chat.work.Background
import app.nookdm.chat.work.Look
import app.nookdm.chat.work.Notifier
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class NookApp : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    val graph: Graph by lazy { Graph(this) }
    override val workManagerConfiguration = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        graph.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { graph.http.client }))
            if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
            add(SvgDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, .25).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(200L * 1024 * 1024).build() }
        .build()
}

data class Banner(val chatId: String, val person: Person?, val title: String, val text: String)

/** What the first launch found to bring back. */
sealed interface Welcome {
    data object Checking : Welcome
    data object Done : Welcome
    /** An empty app. [found] is a copy on this phone, when there is one Android lets the app see. */
    data class Offer(val found: Backup?) : Welcome
}

/** Everything the app is made of, built once. */
class Graph(private val app: Application, private val hosts: Hosts = Hosts(), db: NookDatabase = NookDatabase.open(app), prefsFile: String = "nook", speaker: Speaker = PhoneSpeaker(app)) : Signals {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** One thread for everything friends do, so they never trip over each other. */
    private val life = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    init { World.load(app); Emoji.load(app) }

    val files = MediaFiles(app)
    val repo = Repo(db, PrefsStore(app, scope, prefsFile), scope)
    val http = Http()
    val gemini = Gemini(http, hosts, { repo.keys.value }, { repo.settings })
    val klipy = Klipy(http, hosts, { repo.keys.value }, { repo.device.value.installId })
    val photos = Photos(http, hosts) { repo.keys.value }
    val reels = Reels(http.client, app.cacheDir.resolve("reels"))
    val sounds = SoundPlayer(app)
    val notifier = Notifier(app)
    val engine = ChatEngine(repo, gemini, files, this, life)
    val social = Social(repo, gemini, photos, engine, this)
    val stories = Stories(repo, gemini, photos, engine)
    init { engine.camera = photos }
    val calls: Calls = Calls(repo, engine, object : Line {
        override val foreground get() = this@Graph.foreground
        override val reachable get() = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED && (foreground || repo.settings.notifications && notifier.allowed) && app.getSystemService(AudioManager::class.java).mode == AudioManager.MODE_NORMAL
        override fun audio() = ears()
        override fun talk(p: Person, audio: CallAudio, system: String, first: String, leash: Leash, loud: Boolean): Talk { voices.stop(); return Talk(http.client, hosts, repo.keys.value.gemini, audio, voiceFor(p), system, scope, first, leash, loud) }
        override fun tone(kind: String?) { val s = repo.settings; if (kind == "ring" || kind == "ringback") { if (kind == "ringback" || s.sounds || s.vibration) sounds.loop(s.theme, kind, s.vibration) } else { sounds.stopLoop(); if (kind != null) sounds.play(s.theme, kind) } }
        override fun hold(on: Boolean) = if (on) CallService.start(app) else CallService.stop(app)
        override suspend fun knock(p: Person?) { val c = calls.state.value; if (p == null || c == null) notifier.quiet() else notifier.ringing(p, c, look()) }
    }, life, Cinema(http, hosts, { repo.keys.value }, { repo.settings }))
    /** The microphone and speaker of the next call. Tests put a pretend phone here. */
    var ears: () -> CallAudio = { PhoneAudio(app) }
    init { engine.phone = calls }
    val voices = VoiceNotes(Speech(http, hosts) { repo.keys.value }, app.cacheDir.resolve("voice"), speaker, scope)
    val backup = BackupStore(app, repo, files, scope)
    /** Swap this for a server backed one and the screens stay as they are. */
    val auth: AuthRepository = LocalAuthRepository(repo, scope) { engine.stopAll(); calls.drop(); notifier.clearAll(); endCall(); voices.stop(); onScreen = null; openChat = null; viewing.value = null }
    val welcome = MutableStateFlow<Welcome>(Welcome.Checking)
    val banners = MutableSharedFlow<Banner>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override var openChat: String? = null
        private set
    @Volatile override var foreground = false
        private set
    private var onScreen: String? = null
    /** The chat that is open, for banners that should get out of its way. */
    val viewing = MutableStateFlow<String?>(null)
    private var ticker: Job? = null
    private val turn = Mutex()

    fun start() {
        backup.start()
        Background.start(app)
        scope.launch { bringBack() }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { cameBack() }
            override fun onStop(owner: LifecycleOwner) { wentAway() }
        })
    }

    private fun cameBack() {
        foreground = true
        openChat = onScreen
        onScreen?.let { engine.read(it); notifier.clear(it) }
        calls.moved()
        // Answering from a notification can be too early for the service.
        if (calls.state.value?.let { it.on && !(it.incoming && it.stage == Stage.RINGING) } == true && !CallService.held) CallService.start(app)
        ticker?.cancel()
        ticker = scope.launch { repo.awaitReady(); while (true) { if (welcome.value == Welcome.Done) work(false); delay(15_000) } }
    }

    private fun wentAway() {
        foreground = false
        openChat = null
        // The microphone only stays on behind a notification that says so.
        endCall(); voices.stop()
        calls.state.value?.let { if (it.on && !(it.incoming && it.stage == Stage.RINGING) && !CallService.held) calls.hangUp(it.id) }
        calls.moved()
        ticker?.cancel()
        scope.launch { withContext(life.coroutineContext.minusKey(Job)) { social.boost() }; backup.write(); scheduleNext() }
    }

    fun show(chatId: String?) {
        onScreen = chatId
        viewing.value = chatId
        openChat = if (foreground) chatId else null
        if (chatId != null) { engine.read(chatId); notifier.clear(chatId) }
    }

    /** Leaves [chatId], unless another chat has taken its place already. */
    fun hide(chatId: String) { if (onScreen == chatId) show(null) }

    // ---------- the first launch ----------
    private suspend fun bringBack() {
        repo.awaitReady()
        if (repo.device.value.restoreChecked || repo.session.value != null || repo.unclaimed()) { done(); return }
        val old = WebImport(app, files).takeIf { it.possible }
        val web = old?.let { runCatching { it.read() }.getOrNull() }
        if (web != null) { backup.restore(web); old.forgetKeys(); done(); return }
        welcome.value = Welcome.Offer(runCatching { backup.find()?.second }.getOrNull())
    }

    private suspend fun done() {
        backup.open = true
        if (!repo.device.value.restoreChecked) repo.editDevice { it.copy(restoreChecked = true) }
        welcome.value = Welcome.Done
        if (foreground) scope.launch { work(false) }
        backup.tidy()
    }

    suspend fun restore(b: Backup) { engine.stopAll(); calls.drop(); backup.restore(b); done() }
    suspend fun startFresh() = done()

    suspend fun eraseAll() {
        engine.stopAll(); calls.drop()
        repo.eraseAll(); files.clear(); voices.clear(); notifier.clearAll()
    }

    // ---------- the world, open or closed ----------
    /** Only the friends of whoever is logged in are awake. The others catch up when their account is back. */
    private suspend fun work(wait: Boolean) = turn.withLock {
        if (repo.session.value == null) return@withLock
        withContext(life.coroutineContext.minusKey(Job)) {
            social.settleRequests()
            social.dailyRoll()
            social.settleRequests()
            social.rotate()
            engine.sweep(wait)
            stories.sweep(wait)
            social.rollLore()
        }
    }

    /** Called by WorkManager. */
    suspend fun live() {
        repo.awaitReady()
        if (!repo.device.value.restoreChecked || repo.session.value == null) return
        backup.open = true
        work(true)
        if (!foreground) backup.write()
    }

    fun scheduleNext(after: Boolean = false) = Background.wakeAt(app, if (repo.session.value == null) null else social.nextDue(System.currentTimeMillis()), after)

    /** Developer Mode's test call. It shows what was heard, saves nothing and ends when the app is left. */
    var call: Talk? = null
        private set

    suspend fun testCall(id: String, audio: CallAudio = ears()): Talk? {
        val p = repo.friend(id) ?: return null
        if (calls.busy) return null
        endCall(); voices.stop()
        val now = System.currentTimeMillis(); val system = engine.prompts.system(p, now, call = engine.prompts.onCall(p, now, "They called you and you just picked up."))
        return Talk(http.client, hosts, repo.keys.value.gemini, audio, voiceFor(p), system, scope).also { call = it; it.start() }
    }

    /** Plays a voice note, or pauses it. */
    fun playVoice(m: Message, fail: (String) -> Unit) {
        val words = m.media?.title ?: return
        if (calls.busy) return fail("You're on a call")
        val p = repo.person(m.sender) ?: return fail("They aren't here any more, so nobody can read this one out")
        voices.toggle(m.id, words, voiceFor(p), voiceStyle(p, m.ts), fail)
    }

    /** You looked back at a year. The friend you wrote with the most has something to say about it, once. */
    fun recapSeen(r: Recap) { scope.launch {
        if (repo.prefs.value.recap >= r.year || recapYear(System.currentTimeMillis()) != r.year) return@launch
        repo.editPrefs(quiet = true) { it.copy(recap = r.year) }
        val p = r.top.firstOrNull()?.let { repo.friend(it.first) } ?: return@launch
        if (!r.enough || p.muted || Life.sleep(p, System.currentTimeMillis()) == Sleep.ASLEEP) return@launch
        delay((12_000 * engine.pace).toLong())
        engine.about(p.id, recapNote(r, p.tier >= 2))
    } }

    fun endCall() { call?.hangUp(); call = null }

    /** Developer Mode: runs the background worker now instead of on its own schedule. */
    fun runWorker() = Background.now(app)

    // ---------- from a notification ----------
    fun look() = Look(repo.settings.theme, repo.settings.hideText, repo.session.value.orEmpty())

    suspend fun fromNotification(action: String, chatId: String, account: String, text: String) {
        repo.awaitReady()
        // A notification that outlived its account must not write into another one.
        if (repo.session.value != account || repo.chat(chatId) == null) { notifier.clear(chatId); return }
        engine.read(chatId)
        if (action != Notifier.REPLY || text.isEmpty()) { notifier.clear(chatId); return }
        engine.send(chatId, text.take(2000)).join()
        notifier.replied(chatId, text.take(2000), look())
        backup.open = true
        // The answer may take longer than Android lets this run, so the worker picks it up.
        runWorker(); scheduleNext()
    }

    // ---------- signals from the engine ----------
    override fun sound(kind: String) {
        val s = repo.settings
        if (s.sounds && foreground && !calls.busy) sounds.play(s.theme, kind)
        if (s.vibration && foreground && kind == "react") sounds.buzz(8)
    }

    override fun alert(chatId: String, person: Person?, title: String, text: String, quiet: Boolean) {
        val s = repo.settings
        if (foreground) {
            banners.tryEmit(Banner(chatId, person, title, text))
            if (!quiet) { if (s.sounds && !calls.busy) sounds.play(s.theme, "notif"); if (s.vibration) sounds.buzz(18) }
        } else if (s.notifications && !quiet && notifier.allowed) {
            val group = repo.group(chatId) != null
            scope.launch { notifier.show(chatId, person, title, if (group && person != null) text.removePrefix("${person.shown}: ") else text, group, look()); if (s.sounds && !calls.busy) sounds.play(s.theme, "notif") }
        }
    }
}

val Context.graph: Graph get() = (applicationContext as NookApp).graph
