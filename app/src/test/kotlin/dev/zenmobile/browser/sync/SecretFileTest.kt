package dev.zenmobile.browser.sync

import dev.zenmobile.sync.SyncError
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class SecretFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** In place of the phone's keystore. */
    internal class MemoryKey : SecretFileKey {
        var key: SecretKey? = null
        var broken = false

        override fun current(): SecretKey? = if (broken) throw ProviderException("busy") else key

        override fun create(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }

        override fun forget() {
            key = null
        }
    }

    private val key = MemoryKey()
    private val secret = "labai slapta".toByteArray()
    private lateinit var file: File
    private lateinit var secrets: SecretFile

    @Before
    fun prepare() {
        file = File(folder.root, "account")
        secrets = SecretFile(file, key)
    }

    @Test
    fun `what is written is read back and isn't readable in the file`() {
        assertNull(secrets.read())
        assertFalse(secrets.exists)
        secrets.write("ankstesnis".toByteArray())
        secrets.write(secret)
        assertTrue(secrets.exists)
        assertArrayEquals(secret, SecretFile(file, key).read())
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("slapta"))
        assertEquals(listOf("account"), folder.root.list()!!.toList())
    }

    @Test
    fun `a file that can't be read any more is as good as none`() {
        val spoil =
            listOf<() -> Unit>(
                { key.key = null },
                { key.create() },
                { file.writeBytes(file.readBytes().also { it[20] = (it[20] + 1).toByte() }) },
                { file.writeBytes(byteArrayOf(1, 2, 3)) },
                { file.writeBytes(ByteArray(0)) },
            )
        spoil.forEachIndexed { index, damage ->
            secrets.write(secret)
            damage()
            assertNull("$index", secrets.read())
            assertFalse("$index", secrets.exists)
        }
    }

    @Test
    fun `a busy keystore doesn't cost the secret`() {
        secrets.write(secret)
        key.broken = true
        assertThrows(SyncError.Crypto::class.java) { secrets.read() }
        key.broken = false
        assertArrayEquals(secret, secrets.read())
    }

    @Test
    fun `deleting takes the key along`() {
        secrets.write(secret)
        secrets.delete()
        assertFalse(secrets.exists)
        assertNull(key.key)
        secrets.delete()
    }
}
