package com.shreeji.yourdrive.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only encrypted API credentials are persisted; no backup, logging or export. */
class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("encrypted_credentials", Context.MODE_PRIVATE)
    private val alias = "yourdrive.credentials.v1"
    @Synchronized private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    @Synchronized fun put(name: String, value: String) {
        if (value.isBlank()) { check(prefs.edit().remove(name).commit()) {"Cannot remove encrypted credential."}; return }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        c.updateAAD(name.toByteArray(Charsets.UTF_8))
        val packed = Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(c.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        val previous=prefs.getString(name,null)
        try {
            check(prefs.edit().putString(name, packed).commit()) {"Cannot write encrypted credential."}
            check(get(name)==value) {"Encrypted credential read-back failed."}
        }catch(e:Exception){
            val restore=prefs.edit()
            if(previous==null)restore.remove(name) else restore.putString(name,previous)
            restore.commit()
            throw IllegalStateException("Credential could not be saved and verified.",e)
        }
    }
    fun get(name: String): String? {
        val parts = prefs.getString(name, null)?.split(":") ?: return null
        if (parts.size != 2) return null
        return runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            c.updateAAD(name.toByteArray(Charsets.UTF_8))
            c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)).toString(Charsets.UTF_8)
        }.getOrNull()
    }
    fun present(name:String)=prefs.contains(name)
    fun clear() { check(prefs.edit().clear().commit()){"Could not clear encrypted credentials."} }
}
