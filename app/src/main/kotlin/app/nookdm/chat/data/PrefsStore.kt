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
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first

/** Settings and API keys. The keys are encrypted with a key that never leaves Android's Keystore. */
class PrefsStore(context: Context, scope: CoroutineScope, file: String = "nook") {
    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { context.preferencesDataStoreFile(file) }
    private val prefs = stringPreferencesKey("prefs")
    private val keys = stringPreferencesKey("keys")

    suspend fun readPrefs(): Prefs = store.data.first()[prefs]?.let { runCatching { NookJson.decodeFromString<Prefs>(it) }.getOrNull() } ?: Prefs()
    suspend fun writePrefs(p: Prefs) { store.edit { it[prefs] = NookJson.encodeToString(p) } }

    suspend fun readKeys(): ApiKeys = store.data.first()[keys]?.let { Sealer.open(it) }?.let { runCatching { NookJson.decodeFromString<ApiKeys>(it) }.getOrNull() } ?: ApiKeys()
    suspend fun writeKeys(k: ApiKeys) { val sealed = Sealer.seal(NookJson.encodeToString(k)); store.edit { it[keys] = sealed } }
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
