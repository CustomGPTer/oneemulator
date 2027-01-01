package uk.jj.oneemulator.core

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The app's own lock. [hash] is worked out from the PIN and [salt]; the PIN itself is never kept. */
@Serializable
data class LockData(val salt: String = "", val hash: String = "", val finger: Boolean = false, /** Seconds away before it locks. */ val grace: Int = 60, val wrong: Int = 0, val until: Long = 0) { val on get() = hash.isNotEmpty() }

/**
 * An optional PIN, with the phone's fingerprint or face check if the player likes, on the library and on a game that's
 * been left. The library and the game are two processes, so when either was last in front is noted in a small file.
 */
object Lock {
    lateinit var store: JsonStore<LockData>; private set
    private lateinit var seen: File
    val locked = MutableStateFlow(false)
    val on get() = store.value.on

    /** [cold]: the library has just been started, so it's locked until it's opened. */
    fun init(c: Context, cold: Boolean) { store = JsonStore(File(c.filesDir, "lock.json"), LockData.serializer()) { LockData() }; seen = File(c.filesDir, "lock.seen"); locked.value = cold && on }

    /** One of the app's screens went out of sight. */
    fun left() { if (on) runCatching { seen.writeText(SystemClock.elapsedRealtime().toString()) } }
    /** One came back: it locks when the app's been out of sight for longer than the player chose. */
    fun back() {
        if (!on) { locked.value = false; return }
        val at = runCatching { seen.readText().toLong() }.getOrNull() ?: return; val away = SystemClock.elapsedRealtime() - at
        if (away < 0 || away > maxOf(store.value.grace * 1000L, 2500)) locked.value = true
    }

    private fun hash(pin: String, salt: ByteArray): String = Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded, Base64.NO_WRAP)

    fun set(pin: String) { val s = ByteArray(16).also { SecureRandom().nextBytes(it) }; store.set(store.value.copy(salt = Base64.encodeToString(s, Base64.NO_WRAP), hash = hash(pin, s), wrong = 0, until = 0)); store.flush(); left() }
    fun clear() { store.set(LockData()); store.flush(); locked.value = false }

    /** How many seconds until another PIN can be tried. */
    fun wait(): Int = ((store.value.until - System.currentTimeMillis()) / 1000 + 1).toInt().let { if (store.value.until <= System.currentTimeMillis()) 0 else minOf(it, 900) }

    /** Checks a PIN (a tenth of a second or so, so not on the screen's thread). After five wrong ones there's a wait, doubling each time. */
    fun check(pin: String): Boolean {
        val d = store.value; if (!d.on) return true; if (wait() > 0) return false
        val ok = MessageDigest.isEqual(hash(pin, Base64.decode(d.salt, Base64.NO_WRAP)).toByteArray(), d.hash.toByteArray())
        val n = if (ok) 0 else d.wrong + 1
        store.set(d.copy(wrong = n, until = if (n >= 5) System.currentTimeMillis() + minOf(900L, 30L shl minOf(n - 5, 5)) * 1000 else 0)); store.flush()
        return ok
    }
    fun open() { locked.value = false; left() }

    // ------------------------------------------------------------------ fingerprint or face
    @Suppress("DEPRECATION")
    fun canFinger(c: Context): Boolean = runCatching { val m = c.getSystemService(BiometricManager::class.java); (if (Build.VERSION.SDK_INT >= 30) m.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) else m.canAuthenticate()) == BiometricManager.BIOMETRIC_SUCCESS }.getOrDefault(false)
    private var asking: CancellationSignal? = null
    /** Android's own fingerprint box. [other] is its second button: back to the PIN. */
    fun finger(a: Activity, title: String, other: String, done: (Boolean) -> Unit) {
        stopFinger(); val stop = CancellationSignal(); asking = stop
        runCatching {
            BiometricPrompt.Builder(a).setTitle(title).setNegativeButton(other, a.mainExecutor) { _, _ -> done(false) }.apply { if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK) }.build()
                .authenticate(stop, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) { asking = null; done(true) }
                    override fun onAuthenticationError(code: Int, why: CharSequence?) { asking = null; done(false) }
                })
        }.onFailure { asking = null; done(false) }
    }
    fun stopFinger() { asking?.cancel(); asking = null }

    /** Keeps the app's picture out of the list of recent apps while there's a lock, on phones that can. */
    fun hide(a: Activity) { if (Build.VERSION.SDK_INT >= 33) a.setRecentsScreenshotEnabled(!on) }
}
