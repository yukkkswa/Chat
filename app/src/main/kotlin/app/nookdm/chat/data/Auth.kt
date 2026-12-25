package app.nookdm.chat.data

import android.util.Base64
import app.nookdm.chat.engine.cleanUsername
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the screens may know about an account. */
data class AccountInfo(val id: String, val email: String, val username: String, val name: String, val avatar: String, val hue: Int, val created: Long, /** You can switch to it without its password. */ val open: Boolean)

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    /** Chats from before accounts, used without one. */
    data object Guest : AuthState
    data class SignedIn(val account: AccountInfo) : AuthState
}

/** Which field a problem belongs under. */
enum class Field { EMAIL, USERNAME, NAME, PASSWORD, OTHER }
class AuthError(val field: Field, message: String) : Exception(message)

data class NewAccount(val email: String, val username: String, val name: String, val password: String, val avatar: String = "", /** Take the chats from before accounts along. */ val claim: Boolean = false)

/**
 * Everything the app needs from an account system. The screens only know this interface, so a server can take the place
 * of [LocalAuthRepository] later. Every call throws an [AuthError] with a sentence to show when it doesn't work out.
 */
interface AuthRepository {
    val state: StateFlow<AuthState>
    /** The accounts on this phone, oldest first. */
    val accounts: StateFlow<List<AccountInfo>>
    suspend fun signUp(new: NewAccount)
    suspend fun logIn(email: String, password: String)
    /** Switches to an account that is still logged in on this phone. */
    suspend fun switchTo(id: String)
    /** Goes to the log in screen and keeps the current account logged in. */
    suspend fun addAnother()
    suspend fun logOut()
    suspend fun changePassword(old: String, new: String)
    /** For a forgotten password, after the phone's own screen lock was confirmed. */
    suspend fun resetPassword(email: String, new: String)
    /** Deletes the account and everything in it. */
    suspend fun delete(password: String)
    /** Goes on without an account for now. */
    suspend fun later()
    /** Moves the chats from before accounts into the account that is logged in. */
    suspend fun claim()
}

private val EMAIL = Regex("^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+$")
fun cleanEmail(raw: String) = raw.trim().lowercase()

// Each of these returns what is wrong, or null.
fun emailProblem(raw: String): String? = cleanEmail(raw).let { if (it.isEmpty()) "Enter your email" else if (it.length > 254 || !EMAIL.matches(it)) "That doesn't look like an email" else null }
fun usernameProblem(raw: String): String? = when { raw.isBlank() -> "Pick a username"; cleanUsername(raw) != raw.trim() -> "Only lowercase letters, numbers, periods and underscores"; raw.trim().length < 2 -> "At least 2 characters"; else -> null }
fun passwordProblem(p: String): String? = when { p.isEmpty() -> "Enter a password"; p.length < 8 -> "At least 8 characters"; p.length > 128 -> "At most 128 characters"; p.toSet().size < 3 -> "Too easy to guess"; else -> null }

/** Salted PBKDF2. It is slow on purpose, so a stolen backup can't be tried against millions of passwords quickly. */
object Passwords {
    const val ROUNDS = 600_000
    private const val BITS = 256
    private const val SALT = 16

    fun salt(): String = Base64.encodeToString(ByteArray(SALT).also { SecureRandom().nextBytes(it) }, Base64.NO_WRAP)

    suspend fun hash(password: String, salt: String, rounds: Int = ROUNDS): String = withContext(Dispatchers.Default) {
        val spec = PBEKeySpec(password.toCharArray(), Base64.decode(salt, Base64.NO_WRAP), rounds, BITS)
        try { Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, Base64.NO_WRAP) } finally { spec.clearPassword() }
    }

    suspend fun matches(password: String, a: Account) = MessageDigest.isEqual(hash(password, a.salt, a.rounds).toByteArray(), a.hash.toByteArray())

    /** Whether a record from a file has a hash this app could have made. */
    fun sound(a: Account) = a.rounds in 100_000..5_000_000 && size(a.salt) == SALT && size(a.hash) == BITS / 8
    private fun size(b64: String) = runCatching { Base64.decode(b64, Base64.NO_WRAP).size }.getOrDefault(0)
}

/**
 * Accounts that live on this phone only. [leaving] runs before the app moves from one account to another and stops
 * everything the old one still had going.
 */
class LocalAuthRepository(private val repo: Repo, scope: CoroutineScope, private val leaving: suspend () -> Unit) : AuthRepository {
    private val turn = Mutex()
    private val dao get() = repo.db.accounts()
    private fun Account.info(open: Boolean) = AccountInfo(id, email, username, name, avatar, hue, created, open)

    override val accounts: StateFlow<List<AccountInfo>> = combine(dao.watch(), repo.device) { l, d -> l.map { it.info(it.id in d.remembered) } }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    override val state: StateFlow<AuthState> = combine(accounts, repo.session, repo.loaded) { l, s, loaded ->
        if (!loaded) AuthState.Loading else if (s == null) AuthState.SignedOut else if (s == GUEST) AuthState.Guest else l.find { it.id == s }?.let { AuthState.SignedIn(it) } ?: AuthState.Loading
    }.stateIn(scope, SharingStarted.Eagerly, AuthState.Loading)

    private suspend fun enter(id: String) { leaving(); repo.use(id, (repo.device.value.remembered + id).distinct()) }
    private suspend fun current(): Account = repo.session.value?.let { dao.get(it) } ?: throw AuthError(Field.OTHER, "You aren't logged in.")

    override suspend fun signUp(new: NewAccount) = turn.withLock {
        val email = cleanEmail(new.email); val username = new.username.trim()
        emailProblem(email)?.let { throw AuthError(Field.EMAIL, it) }
        usernameProblem(username)?.let { throw AuthError(Field.USERNAME, it) }
        passwordProblem(new.password)?.let { throw AuthError(Field.PASSWORD, it) }
        if (dao.byEmail(email) != null) throw AuthError(Field.EMAIL, "There's already an account with that email. Log in instead.")
        if (dao.all().any { it.username == username }) throw AuthError(Field.USERNAME, "That username is taken")
        val now = System.currentTimeMillis(); val salt = Passwords.salt()
        val name = new.name.trim().take(32).ifEmpty { username }
        val a = Account(newId(), email, username, name, new.avatar, Math.floorMod(email.hashCode(), 6), salt, Passwords.hash(new.password, salt), Passwords.ROUNDS, now)
        repo.newAccount(a, Profile(name = name, username = username, avatar = new.avatar, hue = a.hue, created = now, statusSince = now))
        leaving()
        if (new.claim) repo.claim(a.id, true)
        enter(a.id)
    }

    override suspend fun logIn(email: String, password: String) = turn.withLock {
        emailProblem(email)?.let { throw AuthError(Field.EMAIL, it) }
        if (password.isEmpty()) throw AuthError(Field.PASSWORD, "Enter your password")
        val a = dao.byEmail(cleanEmail(email)) ?: throw AuthError(Field.EMAIL, "No account on this phone uses that email")
        if (!Passwords.matches(password, a)) throw AuthError(Field.PASSWORD, "That password isn't right")
        enter(a.id)
    }

    override suspend fun switchTo(id: String) = turn.withLock {
        if (id !in repo.device.value.remembered || dao.get(id) == null) throw AuthError(Field.PASSWORD, "Log in to that account first")
        enter(id)
    }

    override suspend fun addAnother() = turn.withLock { leaving(); repo.use(null) }
    override suspend fun logOut() = turn.withLock { val s = repo.session.value; leaving(); repo.use(null, repo.device.value.remembered.filter { it != s }) }

    private suspend fun set(a: Account, password: String) { val salt = Passwords.salt(); repo.editAccount((dao.get(a.id) ?: a).copy(salt = salt, hash = Passwords.hash(password, salt), rounds = Passwords.ROUNDS)) }

    override suspend fun changePassword(old: String, new: String) = turn.withLock {
        val a = current()
        if (!Passwords.matches(old, a)) throw AuthError(Field.OTHER, "Your current password isn't right")
        passwordProblem(new)?.let { throw AuthError(Field.PASSWORD, it) }
        if (old == new) throw AuthError(Field.PASSWORD, "That's the password you already have")
        set(a, new)
    }

    override suspend fun resetPassword(email: String, new: String) = turn.withLock {
        val a = dao.byEmail(cleanEmail(email)) ?: throw AuthError(Field.EMAIL, "No account on this phone uses that email")
        passwordProblem(new)?.let { throw AuthError(Field.PASSWORD, it) }
        set(a, new)
    }

    override suspend fun delete(password: String) = turn.withLock {
        val a = current()
        if (!Passwords.matches(password, a)) throw AuthError(Field.PASSWORD, "That password isn't right")
        leaving()
        repo.use(null, repo.device.value.remembered.filter { it != a.id })
        repo.removeAccount(a.id)
    }

    override suspend fun later() = turn.withLock { leaving(); repo.use(GUEST) }
    override suspend fun claim() = turn.withLock { val a = current(); leaving(); repo.claim(a.id, false) }
}
