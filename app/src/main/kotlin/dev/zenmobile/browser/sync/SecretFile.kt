package dev.zenmobile.browser.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.zenmobile.sync.SyncError
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One secret, kept encrypted in [file]. */
internal class SecretFile(
    private val file: File,
    private val key: SecretFileKey,
) {
    private val unfinished = File(file.path + ".new")

    val exists: Boolean get() = file.isFile

    /** Whether there is anything to delete, even something that wasn't finished. */
    val left: Boolean get() = exists || unfinished.isFile

    /** What was written last. Null if nothing was, or if it can never be read again: then the file goes too. */
    fun read(): ByteArray? {
        val sealed =
            try {
                file.readBytes()
            } catch (_: FileNotFoundException) {
                return null
            }
        val secret = withKeystore { key.current()?.let { open(sealed, it) } }
        if (secret == null) delete()
        return secret
    }

    /** All of [secret] gets there or none of it. Each time with a new key, so a broken old one doesn't matter. */
    fun write(secret: ByteArray) {
        val sealed = withKeystore { seal(secret, key.create()) }
        FileOutputStream(unfinished).use {
            it.write(sealed)
            it.fd.sync()
        }
        Files.move(unfinished.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    fun delete() {
        file.delete()
        unfinished.delete()
        // Without its file the key opens nothing: no harm if it stays.
        runCatching { key.forget() }
    }

    private fun seal(
        secret: ByteArray,
        key: SecretKey,
    ): ByteArray {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.iv + cipher.doFinal(secret)
    }

    private fun open(
        sealed: ByteArray,
        key: SecretKey,
    ): ByteArray? {
        if (sealed.size < IV_BYTES + TAG_BITS / 8) return null
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        return try {
            cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        } catch (_: AEADBadTagException) {
            null
        }
    }

    /** Phones' keystores fail in many ways, not all of them declared; what was written may still be fine. */
    private fun <T> withKeystore(work: () -> T): T =
        try {
            work()
        } catch (e: Exception) {
            throw SyncError.Crypto("keystore: ${e::class.simpleName}")
        }

    private companion object {
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** The key of one [SecretFile]. */
internal interface SecretFileKey {
    /** Null if there is none any more. */
    fun current(): SecretKey?

    /** Takes the place of the current one. */
    fun create(): SecretKey

    fun forget()
}

/** A key that never leaves the phone's keystore: a copy of the file is useless elsewhere. */
internal class KeystoreKey(private val alias: String) : SecretFileKey {
    private val store by lazy { KeyStore.getInstance(STORE).apply { load(null) } }

    override fun current(): SecretKey? = store.getKey(alias, null) as SecretKey?

    override fun create(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    override fun forget() = store.deleteEntry(alias)

    private companion object {
        const val STORE = "AndroidKeyStore"
    }
}
