package com.wultonhan.cursorxr

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only the separately signed local edition has an experience asset. */
internal class Edition(val account: Account?, val contact: String) {
    companion object {
        fun read(context: Context): Edition = runCatching {
            context.assets.open("cursorxr.experience").bufferedReader().use { reader ->
                val account = Account.official(requireNotNull(reader.readLine()))
                val contact = reader.readLine().orEmpty()
                require(contact.isEmpty() || contact.matches(Regex("[A-Za-z0-9_-]{4,32}")))
                Edition(account, contact)
            }
        }.getOrDefault(Edition(null, ""))
    }
}

internal class Vault(private val app: Context) {
    private val prefs = app.getSharedPreferences("model_v1", Context.MODE_PRIVATE)
    private val alias = app.packageName + ".account.v1"
    val mode: Mode? get() = prefs.getString("choice", null)?.let { value ->
        Mode.entries.firstOrNull { it.name == value }
    }
    val hasPersonal get() = prefs.contains("sealed")
    fun choose(choice: Mode) {
        require(choice != Mode.PERSONAL || hasPersonal)
        check(prefs.edit().putString("choice", choice.name).commit())
    }
    fun forget() {
        val editor = prefs.edit().remove("sealed")
        if (mode == Mode.PERSONAL) editor.putString("choice", Mode.LOCAL.name)
        check(editor.commit())
        runCatching { store().deleteEntry(alias) }
    }
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun secret(create: Boolean): SecretKey {
        (store().getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        val spec = KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }
    fun save(account: Account) {
        require(account.mode == Mode.PERSONAL)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret(true))
        check(cipher.iv.size == 12)
        cipher.updateAAD(alias.toByteArray())
        val bytes = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { it.writeUTF(account.base); it.writeUTF(account.model); it.writeUTF(account.key) }
        }.toByteArray()
        val envelope = try { cipher.iv + cipher.doFinal(bytes) } finally { bytes.fill(0) }
        check(prefs.edit().putString("sealed", Base64.encodeToString(envelope, Base64.NO_WRAP))
            .putString("choice", Mode.PERSONAL.name).commit())
    }
    fun load(): Account {
        val packed = Base64.decode(requireNotNull(prefs.getString("sealed", null)), Base64.NO_WRAP)
        require(packed.size in 29..2048)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(false), GCMParameterSpec(128, packed, 0, 12))
        cipher.updateAAD(alias.toByteArray())
        val bytes = cipher.doFinal(packed, 12, packed.size - 12)
        return try {
            DataInputStream(ByteArrayInputStream(bytes)).use { Account.personal(it.readUTF(), it.readUTF(), it.readUTF()) }
        } finally { bytes.fill(0) }
    }
}

/** The provider wallet is authoritative across devices. Never expose its exact value to visitors. */
internal class LocalBudget(context: Context, account: Account) : Meter {
    private val prefs = context.getSharedPreferences("review_" + account.fingerprint(), Context.MODE_PRIVATE)
    private var spend = Spend(used = prefs.getLong("used", 0L),
        balance = prefs.getLong("wallet", -1L).takeIf { it >= 0 },
        threshold = prefs.getInt("threshold", 0),
        // Reservations already count as used if the process dies without a receipt.
        confirmedEmpty = prefs.getBoolean("confirmedEmpty", false))

    private fun update(next: Spend) {
        check(prefs.edit().putLong("used", next.used).putLong("wallet", next.balance ?: -1L)
            .putInt("threshold", next.threshold).putBoolean("confirmedEmpty",next.confirmedEmpty).commit())
        if (next.threshold != 0 && next.threshold != spend.threshold)
            android.util.Log.w("CursorXR", "Review allowance below " + next.threshold + " CNY")
        spend = next
    }
    @Synchronized override fun observe(funds: Funds) {
        update(spend.observe(funds))
        if (!funds.available || spend.left == 0L) throw ModelError(ServiceIssue.BUDGET)
    }
    @Synchronized override fun reserve(amount: Long) { update(spend.reserve(amount)) }
    @Synchronized override fun settle(reserved: Long, cost: Long?) { update(spend.settle(reserved, cost)) }
}
