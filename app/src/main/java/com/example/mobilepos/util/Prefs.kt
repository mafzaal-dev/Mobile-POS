package com.example.mobilepos.util

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom

/** Shop settings and PIN, kept in SharedPreferences. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var shopName: String
        get() = sp.getString("shopName", "") ?: ""
        set(v) = sp.edit { putString("shopName", v) }
    var shopPhone: String
        get() = sp.getString("shopPhone", "") ?: ""
        set(v) = sp.edit { putString("shopPhone", v) }
    var shopAddress: String
        get() = sp.getString("shopAddress", "") ?: ""
        set(v) = sp.edit { putString("shopAddress", v) }
    var receiptFooter: String
        get() = sp.getString("receiptFooter", "") ?: ""
        set(v) = sp.edit { putString("receiptFooter", v) }
    var lastBackup: Long
        get() = sp.getLong("lastBackup", 0)
        set(v) = sp.edit { putLong("lastBackup", v) }

    var modelsSyncedAt: Long
        get() = sp.getLong("modelsSyncedAt", 0)
        set(v) = sp.edit { putLong("modelsSyncedAt", v) }

    /** First launch shows PIN setup (which can be skipped). */
    var pinAsked: Boolean
        get() = sp.getBoolean("pinAsked", false)
        set(v) = sp.edit { putBoolean("pinAsked", v) }

    val hasPin: Boolean get() = sp.contains("pinHash")

    fun setPin(pin: String?) = sp.edit {
        remove("pinFails"); remove("pinWait"); remove("pinUntil") // a new PIN starts with a clean slate
        if (pin == null) { remove("pinHash"); remove("pinSalt"); return@edit }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        putString("pinSalt", salt)
        putString("pinHash", hash(salt, pin))
    }

    /**
     * Millis until another PIN attempt is allowed (0 = now). Uses the uptime clock, which the user
     * cannot change in Settings; after a reboot (uptime restarts) the full wait starts again.
     */
    fun pinWaitMillis(): Long {
        val wait = sp.getLong("pinWait", 0)
        if (wait == 0L) return 0
        val until = sp.getLong("pinUntil", 0)
        val now = SystemClock.elapsedRealtime()
        if (now < until - wait) { // rebooted since the lock began
            sp.edit(commit = true) { putLong("pinUntil", now + wait) }
            return wait
        }
        return (until - now).coerceAtLeast(0)
    }

    /** Checks the PIN. After 5 wrong tries each further miss locks entry for 30s, 60s, 120s... (max 1h). */
    fun checkPin(pin: String): Boolean {
        val salt = sp.getString("pinSalt", null) ?: return true
        if (pinWaitMillis() > 0) return false
        // Count the attempt on disk before checking, so killing the app can't skip it.
        val fails = sp.getInt("pinFails", 0) + 1
        sp.edit(commit = true) {
            putInt("pinFails", fails)
            if (fails >= 5) {
                val wait = minOf(30_000L shl (fails - 5).coerceAtMost(7), 3_600_000L)
                putLong("pinWait", wait)
                putLong("pinUntil", SystemClock.elapsedRealtime() + wait)
            }
        }
        val ok = MessageDigest.isEqual(hash(salt, pin).toByteArray(), sp.getString("pinHash", "")!!.toByteArray())
        if (ok) sp.edit(commit = true) { putInt("pinFails", 0); remove("pinWait"); remove("pinUntil") }
        return ok
    }

    private fun hash(salt: String, pin: String) =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
