package com.lumera.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException

class SecureStoreTest {
    @Test fun `only a store that can't be read any more is emptied`() {
        assertTrue(SecureStore.unreadable(AEADBadTagException()))
        assertTrue(SecureStore.unreadable(GeneralSecurityException(RuntimeException(AEADBadTagException()))))
        assertFalse(SecureStore.unreadable(java.security.KeyStoreException("busy")))
        assertFalse(SecureStore.unreadable(java.security.ProviderException("Keystore operation failed")))
    }
}
