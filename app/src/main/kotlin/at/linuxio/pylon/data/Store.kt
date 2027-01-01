package at.linuxio.pylon.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.linuxio.pylon.api.Address
import at.linuxio.pylon.api.Product
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Theme { SYSTEM, LIGHT, DARK }

@Serializable
data class Node(val host: String, val port: Int)

/** One server or cluster as it was set up. [secret] and [ticket] are sealed by the [Vault]. */
@Serializable
data class Server(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val product: Product = Product.VE,
    val host: String,
    val port: Int,
    /** The user with realm ("root@pam"), or the whole id of a token ("root@pam!phone"). */
    val user: String,
    val token: Boolean = false,
    val secret: String? = null,
    val ticket: String? = null,
    /** Fingerprints of certificates that are this server's. */
    val pins: List<String> = emptyList(),
    /** The other nodes of the cluster, for when the first does not answer. */
    val nodes: List<Node> = emptyList(),
) {
    val addresses get() = listOf(Address(host, port)) + nodes.map { Address(it.host, it.port) }.filter { it.host != host || it.port != port }
}

@Serializable
data class Settings(
    val theme: Theme = Theme.SYSTEM,
    val hue: Int = 0,
    val servers: List<Server> = emptyList(),
    val current: String? = null,
    /** Fingerprint, face or the phone's PIN before anything is shown. */
    val lock: Boolean = false,
    /** Look every quarter of an hour whether something failed. */
    val watch: Boolean = false,
    /** Tell also when a server does not answer. Only of use if the phone reaches it from everywhere. */
    val absent: Boolean = false,
    /** How many percent of a storage are too many; over 100 is never. */
    val full: Int = 90,
) {
    val server: Server? get() = servers.firstOrNull { it.id == current } ?: servers.firstOrNull()
}

/** Keeps secrets so that only this app on this phone can read them. */
interface Vault {
    fun seal(text: String): String
    /** null if it cannot be opened any more. */
    fun open(sealed: String): String?
}

/** Encrypts with a key that is made in the phone's key store and never leaves it. */
class PhoneVault : Vault {
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    override fun seal(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(text.encodeToByteArray()))
    }

    override fun open(sealed: String): String? = runCatching {
        val bytes = Base64.getDecoder().decode(sealed)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12)) }
        cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }.getOrNull()

    private companion object {
        const val ALIAS = "servers"
    }
}

class Store(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val now = MutableStateFlow(read())
    val settings: StateFlow<Settings> get() = now
    /**
     * The same for pages to read: whoever does is drawn anew in the very picture in which it has changed. Read from
     * [settings], a page would go on for a while with what it was made for, and ask one server for what another has.
     */
    var shown by mutableStateOf(now.value)
        private set

    private fun read() = preferences.getString("settings", null)
        ?.let { runCatching { json.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings()

    @Synchronized
    fun change(how: (Settings) -> Settings) {
        val next = how(now.value)
        if (next == now.value) return
        preferences.edit().putString("settings", json.encodeToString(Settings.serializer(), next)).apply()
        now.value = next
        shown = next
    }

    fun change(id: String, how: (Server) -> Server) = change { s -> s.copy(servers = s.servers.map { if (it.id == id) how(it) else it }) }
}
