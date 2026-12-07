package com.astrokkidd.deadlauncher.security

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import com.astrokkidd.deadlauncher.data.WeatherApp
import com.astrokkidd.deadlauncher.data.ClockApp
import android.provider.CalendarContract
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.max
import kotlin.math.min

data class SecurityState(
    val hasMaster: Boolean = false,
    /** Every app that isn't a favorite needs the alignment game to open. */
    val fullLock: Boolean = true,
    /** Apps exempt from FULL LOCK (lock removed in admin mode). */
    val unlocked: Set<String> = emptySet(),
    /** Apps removed from the drawer, reachable only via the vault (admin mode + game). */
    val hidden: Set<String> = emptySet(),
    /** Friction, part 1: a forced wait of [delaySeconds]. */
    val waitEnabled: Boolean = true,
    val delaySeconds: Int = 10,
    /** Friction, part 2: type a confession. */
    val requirePhrase: Boolean = false,
    /** Friction, part 3: the alignment game (the vault always plays it). */
    val requireGame: Boolean = true,
    val failedAttempts: Int = 0,
    val lockoutUntil: Long = 0L,
)

/**
 * Credentials and lock rules. The master password is only ever stored as a salted PBKDF2
 * hash. Every third wrong password triggers a lockout that doubles each time, from 30 s up
 * to 1 h.
 */
class SecurityStore(context: Context) {
    private val prefs = context.getSharedPreferences("launcher_security", Context.MODE_PRIVATE)

    init {
        // Leftovers from the PIN / per-app-lock era.
        if (prefs.contains(K_OLD_PIN) || prefs.contains(K_OLD_LOCKED) || prefs.contains(K_OLD_SCRAMBLE)) {
            prefs.edit(commit = true) {
                remove(K_OLD_PIN)
                remove(K_OLD_LOCKED)
                remove(K_OLD_SCRAMBLE)
            }
        }
    }

    init {
        // Apps the home screen opens directly (clock, calendar, weather) start unlocked.
        // On upgrade the home screen's apps are added back (never removed), so they open freely.
        if (prefs.getInt(K_SEED_VERSION, 0) < SEED_VERSION) {
            val next = (prefs.getStringSet(K_UNLOCKED, null)?.toSet() ?: emptySet()) + homeScreenApps(context)
            prefs.edit(commit = true) {
                putStringSet(K_UNLOCKED, next)
                putInt(K_SEED_VERSION, SEED_VERSION)
            }
        }
    }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<SecurityState> = _state.asStateFlow()

    // --- credentials ---
    fun setMaster(password: String) = write { putString(K_MASTER, Secrets.hash(password)) }
    fun verifyMaster(password: String) = prefs.getString(K_MASTER, null)?.let { Secrets.verify(password, it) } ?: false

    // --- rules ---
    fun setFullLock(on: Boolean) = write { putBoolean(K_FULL_LOCK, on) }

    fun setUnlocked(pkg: String, unlocked: Boolean) = write {
        putStringSet(K_UNLOCKED, _state.value.unlocked.let { if (unlocked) it + pkg else it - pkg })
    }

    fun setHidden(pkg: String, hidden: Boolean) = write {
        putStringSet(K_HIDDEN, _state.value.hidden.let { if (hidden) it + pkg else it - pkg })
    }

    fun setDelay(seconds: Int) = write { putInt(K_DELAY, seconds) }
    fun setWaitEnabled(on: Boolean) = write { putBoolean(K_WAIT, on) }
    fun setRequirePhrase(on: Boolean) = write { putBoolean(K_PHRASE, on) }
    fun setRequireGame(on: Boolean) = write { putBoolean(K_GAME, on) }

    // --- attempts / lockout ---
    fun lockoutRemainingMs(): Long = max(0L, prefs.getLong(K_LOCKOUT, 0L) - System.currentTimeMillis())

    fun recordFailure() {
        val fails = prefs.getInt(K_FAILS, 0) + 1
        var until = prefs.getLong(K_LOCKOUT, 0L)
        if (fails % 3 == 0) {
            val step = min(fails / 3 - 1, 7)
            until = System.currentTimeMillis() + min(30_000L shl step, 3_600_000L)
        }
        write {
            putInt(K_FAILS, fails)
            putLong(K_LOCKOUT, until)
        }
    }

    fun recordSuccess() = write { putInt(K_FAILS, 0) }

    private fun write(block: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit(commit = true, action = block)
        _state.value = load()
    }

    private fun load() = SecurityState(
        hasMaster = prefs.contains(K_MASTER),
        fullLock = prefs.getBoolean(K_FULL_LOCK, true),
        unlocked = prefs.getStringSet(K_UNLOCKED, null)?.toSet() ?: emptySet(),
        hidden = prefs.getStringSet(K_HIDDEN, null)?.toSet() ?: emptySet(),
        // Before the toggle existed, a 0s wait meant "off".
        waitEnabled = prefs.getBoolean(K_WAIT, prefs.getInt(K_DELAY, 10) > 0),
        delaySeconds = prefs.getInt(K_DELAY, 10).takeIf { it > 0 } ?: 10,
        requirePhrase = prefs.getBoolean(K_PHRASE, false),
        requireGame = prefs.getBoolean(K_GAME, true),
        failedAttempts = prefs.getInt(K_FAILS, 0),
        lockoutUntil = prefs.getLong(K_LOCKOUT, 0L),
    )

    private companion object {
        const val K_MASTER = "master_hash"
        const val K_FULL_LOCK = "full_lock"
        const val K_UNLOCKED = "unlocked_pkgs"
        const val K_SEED_VERSION = "home_apps_seed"
        const val SEED_VERSION = 4
        const val K_HIDDEN = "hidden_pkgs"
        const val K_DELAY = "delay_seconds"
        const val K_PHRASE = "require_phrase"
        const val K_WAIT = "wait_enabled"
        const val K_GAME = "require_game"
        const val K_FAILS = "failed_attempts"
        const val K_LOCKOUT = "lockout_until"
        const val K_OLD_PIN = "pin_hash"
        const val K_OLD_LOCKED = "locked_pkgs"
        const val K_OLD_SCRAMBLE = "scramble"
    }
}
/** Packages behind the home screen's own shortcuts: the clock, the calendar and the weather app. */
fun homeScreenApps(context: Context): Set<String> {
    val pm = context.packageManager
    val clock = ClockApp.find(context)
    return (listOfNotNull(clock) + calendarApps(context) + listOfNotNull(WeatherApp.find(context)))
        .filter { it != "android" }.toSet()
}

/** Every calendar app, not just the default: a phone often has both its maker's and Google's. */
fun calendarApps(context: Context): Set<String> {
    val pm = context.packageManager
    val view = Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build())
    val category = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
    return listOf(view, category)
        .flatMap { pm.queryIntentActivities(it, PackageManager.MATCH_ALL) }
        .map { it.activityInfo.packageName }
        .filter { it != "android" }
        .toSet()
}

private object Secrets {
    private const val ITERATIONS = 12_000

    fun hash(secret: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return enc(salt) + ":" + enc(derive(secret, salt))
    }

    fun verify(secret: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 2) return false
        return MessageDigest.isEqual(derive(secret, dec(parts[0])), dec(parts[1]))
    }

    private fun derive(secret: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(secret.toCharArray(), salt, ITERATIONS, 256))
            .encoded

    private fun enc(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun dec(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
