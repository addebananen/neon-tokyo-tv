package com.lumera.app.youtube

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LocalResume's lists are read on every box: no call may reach a collection method that only newer
 * Java (and Android 15) has. Run 615's Library closed the app on a LinkedHashSet's own reversed()
 * (Android 15's SequencedSet), which a JDK 17 run of these tests throws on too.
 */
class LocalResumeTest {
    @Test
    fun historyAndWatchingReadWithoutNewerCollectionMethods() {
        assertTrue(LocalResume.history().isEmpty())
        assertTrue(LocalResume.watching().isEmpty())
    }
}
