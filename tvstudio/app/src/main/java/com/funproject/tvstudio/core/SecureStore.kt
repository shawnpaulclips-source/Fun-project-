package com.funproject.tvstudio.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small encrypted key/value store for pairing tokens, PSKs, client keys and certificate pins.
 * The AES-256-GCM key never leaves AndroidKeyStore; the blob on disk is iv(12) + ciphertext.
 */
class SecureStore(context: Context) {
    private val file = File(context.filesDir, "secure.bin")
    private val lock = Any()
    private var cache: MutableMap<String, String>? = null

    private val mapSer = MapSerializer(String.serializer(), String.serializer())

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun load(): MutableMap<String, String> {
        cache?.let { return it }
        val map = runCatching {
            if (!file.exists()) return@runCatching mutableMapOf()
            val raw = file.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
            val plain = cipher.doFinal(raw, 12, raw.size - 12)
            Net.json.decodeFromString(mapSer, plain.decodeToString()).toMutableMap()
        }.getOrElse { mutableMapOf() }
        cache = map
        return map
    }

    private fun persist(map: Map<String, String>) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val body = cipher.doFinal(Net.json.encodeToString(mapSer, map).encodeToByteArray())
        val tmp = File(file.parentFile, "secure.bin.tmp")
        tmp.writeBytes(cipher.iv + body)
        tmp.renameTo(file)
    }

    fun get(k: String): String? = synchronized(lock) { load()[k] }

    fun put(k: String, v: String) = synchronized(lock) {
        val m = load()
        if (m[k] == v) return@synchronized
        m[k] = v
        persist(m)
    }

    fun remove(prefix: String) = synchronized(lock) {
        val m = load()
        if (m.keys.removeAll { it.startsWith(prefix) }) persist(m)
    }

    companion object {
        private const val ALIAS = "tvstudio.secure.v1"
    }
}
