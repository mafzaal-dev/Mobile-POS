package com.example.mobilepos.util

import android.content.Context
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
        if (pin == null) { remove("pinHash"); remove("pinSalt"); return@edit }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        putString("pinSalt", salt)
        putString("pinHash", hash(salt, pin))
    }

    fun checkPin(pin: String): Boolean {
        val salt = sp.getString("pinSalt", null) ?: return true
        return MessageDigest.isEqual(hash(salt, pin).toByteArray(), sp.getString("pinHash", "")!!.toByteArray())
    }

    private fun hash(salt: String, pin: String) =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
