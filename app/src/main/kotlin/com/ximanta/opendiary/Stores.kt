package com.ximanta.opendiary

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/** The secret the backend expects. It authorises sync; it does not lock the app. */
object PasscodeStore {
    private const val FILE = "daymark_secure"
    private const val KEY = "api_passcode"

    fun hasPasscode(ctx: Context): Boolean = !get(ctx).isNullOrEmpty()

    fun get(ctx: Context): String? =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)

    fun save(ctx: Context, code: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, code).apply()
    }
}

/** 4-digit app lock. Only a salted hash is stored. */
object PinStore {
    private const val MAX_TRIES = 5
    private const val COOLDOWN_MS = 30_000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("daymark_lock", Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context) = prefs(ctx).contains("hash")

    fun set(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val encoded = Base64.encodeToString(salt, Base64.NO_WRAP)
        prefs(ctx).edit().clear().putString("salt", encoded).putString("hash", hash(encoded, pin)).apply()
    }

    fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()

    fun secondsLocked(ctx: Context): Long =
        ((prefs(ctx).getLong("until", 0L) - System.currentTimeMillis() + 999) / 1000).coerceIn(0, COOLDOWN_MS / 1000)

    fun verify(ctx: Context, pin: String): Boolean {
        if (secondsLocked(ctx) > 0) return false
        val p = prefs(ctx)
        val ok = hash(p.getString("salt", "")!!, pin) == p.getString("hash", null)
        val tries = if (ok) 0 else p.getInt("tries", 0) + 1
        val edit = p.edit().putInt("tries", tries % MAX_TRIES)
        if (tries >= MAX_TRIES) edit.putLong("until", System.currentTimeMillis() + COOLDOWN_MS)
        edit.apply()
        return ok
    }

    private fun hash(salt: String, pin: String): String = Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()), Base64.NO_WRAP
    )
}
