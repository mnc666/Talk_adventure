package com.englishwei.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.englishwei.app.domain.VisionFailure
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// The token is never embedded in the app, a Room row, settings state, or a log message.
class ArkKeyStore(directory: File, private val alias: String = "englishwei.ark.v1") {
    private val file = AtomicFile(File(directory, "$alias.bin"))
    private val keys get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")

    @Synchronized fun configured(): Boolean = file.baseFile.isFile

    private fun generate(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }

    @Synchronized fun save(input: String) {
        val token = input.trim()
        require(validArkToken(token))
        val key = keys.getKey(alias, null) as? SecretKey ?: generate()
        val cipher = cipher().apply { init(Cipher.ENCRYPT_MODE, key) }
        val iv = cipher.iv
        check(iv.size == 12)
        val clear = token.toByteArray()
        val encrypted = try { cipher.doFinal(clear) } finally { clear.fill(0) }
        val stream = file.startWrite()
        try {
            stream.write(iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    @Synchronized fun read(): String {
        if (!configured()) throw VisionFailure("请先在「豆包识图」中填写方舟 API Key。")
        try {
            val key = requireNotNull(keys.getKey(alias, null) as? SecretKey)
            val data = file.readFully()
            require(data.size in 29..1052)
            val cipher = cipher().apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12))
            }
            val bytes = cipher.doFinal(data, 12, data.size - 12)
            return try { String(bytes, Charsets.UTF_8).also { require(validArkToken(it)) } }
                finally { bytes.fill(0) }
        } catch (_: Exception) {
            throw VisionFailure("无法读取本机密钥，请在「豆包识图」清除后重新填写。")
        }
    }

    @Synchronized fun clear() {
        keys.deleteEntry(alias)
        file.delete()
        check(!configured())
    }
}

fun validArkToken(token: String) = token.length in 8..1024 &&
    token.all { it.code in 33..126 } && !token.contains("://")
