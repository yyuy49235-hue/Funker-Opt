package com.funkeropt.safety

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Device-local password gate for advanced/test sections. Passwords are never stored in plain text. */
class PasswordGate(context: Context) {
    private val prefs = context.getSharedPreferences("funker_advanced_gate", Context.MODE_PRIVATE)
    private val random = SecureRandom()
    private val iterations = 180_000
    private val keyBits = 256
    private val saltKey = "salt_b64"
    private val hashKey = "hash_b64"

    fun isConfigured(): Boolean = prefs.contains(saltKey) && prefs.contains(hashKey)

    @Synchronized fun setPassword(password: CharArray) {
        require(password.size >= 8) { "كلمة المرور لازم تكون 8 أحرف على الأقل" }
        val salt = ByteArray(16).also(random::nextBytes)
        val derived = derive(password, salt)
        prefs.edit()
            .putString(saltKey, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(hashKey, Base64.encodeToString(derived, Base64.NO_WRAP))
            .apply()
        password.fill('\u0000')
        derived.fill(0)
    }

    fun verify(password: CharArray): Boolean {
        val salt = decode(saltKey) ?: run {
            password.fill('\u0000')
            return false
        }
        val expected = decode(hashKey) ?: run {
            password.fill('\u0000')
            return false
        }
        val actual = try { derive(password, salt) } finally { password.fill('\u0000') }
        return try { MessageDigest.isEqual(expected, actual) } finally {
            expected.fill(0)
            actual.fill(0)
        }
    }

    private fun decode(key: String): ByteArray? = runCatching {
        Base64.decode(prefs.getString(key, null), Base64.NO_WRAP)
    }.getOrNull()

    private fun derive(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, keyBits)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }
}
