package io.captain.tools.core.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptionManagerTest {

    private lateinit var encryptionManager: EncryptionManager

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        encryptionManager = EncryptionManager.getInstance(context)
    }

    @Test
    fun testEncryptionDecryption() {
        val originalText = "SecretToken123!@#"
        val encrypted = encryptionManager.encrypt(originalText)
        
        assertNotEquals(originalText, encrypted)
        
        val decrypted = encryptionManager.decrypt(encrypted)
        assertEquals(originalText, decrypted)
    }

    @Test
    fun testEncryptionOutputIsDifferent() {
        val text = "ConsistencyTest"
        val encrypted1 = encryptionManager.encrypt(text)
        val encrypted2 = encryptionManager.encrypt(text)
        
        // AEAD usually produces different ciphertexts for the same plaintext due to random IV
        assertNotEquals(encrypted1, encrypted2)
        
        assertEquals(text, encryptionManager.decrypt(encrypted1))
        assertEquals(text, encryptionManager.decrypt(encrypted2))
    }
}
