package app.nookdm.chat.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import app.nookdm.chat.net.at
import app.nookdm.chat.net.bool
import app.nookdm.chat.net.str
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.decodeFromJsonElement

/** Settings and API keys, per account, and what the phone itself remembers. The keys are encrypted with a key that never leaves Android's Keystore. */
class PrefsStore(context: Context, scope: CoroutineScope, file: String = "nook") {
    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { context.preferencesDataStoreFile(file) }
    private val device = stringPreferencesKey("device")
    /** The names without an account are from before there were accounts. The keys without one are the shared keys. */
    private fun prefs(account: String) = stringPreferencesKey(if (account == GUEST) "prefs" else "prefs:$account")
    private fun keys(account: String) = stringPreferencesKey(if (account == GUEST) "keys" else "keys:$account")

    /** Before version 3.1 all of this was part of the settings, so the first read takes it from there. */
    suspend fun readDevice(): Device {
        val d = store.data.first()
        d[device]?.let { t -> runCatching { NookJson.decodeFromString<Device>(t) }.getOrNull()?.let { return it } }
        val old = d[prefs(GUEST)]?.let { runCatching { NookJson.parseToJsonElement(it) }.getOrNull() } ?: return Device()
        val s = old.at("settings")
        return runCatching { NookJson.decodeFromJsonElement<Device>(old) }.getOrDefault(Device()).run { copy(theme = s.at("theme").str(), autosave = s.at("autosave").bool() ?: true, backupKeys = s.at("backupKeys").bool() ?: true, exportKeys = s.at("exportKeys").bool() ?: false) }
    }
    suspend fun writeDevice(d: Device) { store.edit { it[device] = NookJson.encodeToString(d) } }

    suspend fun readPrefs(account: String): Prefs? = store.data.first()[prefs(account)]?.let { runCatching { NookJson.decodeFromString<Prefs>(it) }.getOrNull() }
    suspend fun writePrefs(account: String, p: Prefs) { store.edit { it[prefs(account)] = NookJson.encodeToString(p) } }

    suspend fun readKeys(account: String): ApiKeys? = store.data.first()[keys(account)]?.let { Sealer.open(it) }?.let { runCatching { NookJson.decodeFromString<ApiKeys>(it) }.getOrNull() }
    suspend fun writeKeys(account: String, k: ApiKeys) { val sealed = Sealer.seal(NookJson.encodeToString(k)); store.edit { it[keys(account)] = sealed } }

    /** Forgets one account's settings and its own keys. The shared keys stay. */
    suspend fun forget(account: String) { store.edit { it.remove(prefs(account)); if (account != GUEST) it.remove(keys(account)) } }
    suspend fun clear() { store.edit { it.clear() } }
}

private object Sealer {
    private const val ALIAS = "nook-api-keys"
    private const val MODE = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    // A few phones ship a broken Keystore. There the value stays in the app's private storage as it is ("p:").
    fun seal(text: String): String = try {
        val c = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
        "e:" + Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    } catch (e: Exception) {
        Log.w("Nook", "Keystore isn't available", e)
        "p:$text"
    }

    fun open(sealed: String): String? = when {
        sealed.startsWith("p:") -> sealed.drop(2)
        else -> runCatching {
            val raw = Base64.decode(sealed.drop(2), Base64.NO_WRAP)
            val c = Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)) }
            String(c.doFinal(raw, 12, raw.size - 12))
        }.getOrNull()
    }
}
