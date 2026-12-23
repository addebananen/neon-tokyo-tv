package com.lumera.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class OsExtraLineTest {
    @Test fun kindAndMonth() = assertEquals("Trailer  ·  Feb 2024", osExtraLine("Trailer", "2024-02-15T17:00:13.000Z"))
    @Test fun kindInSentenceCase() = assertEquals("Behind the scenes  ·  Mar 2024", osExtraLine("Behind the Scenes", "2024-03-01T10:00:00.000Z"))
    @Test fun noDate() = assertEquals("Teaser", osExtraLine("Teaser", null))
    @Test fun badDate() = assertEquals("Clip", osExtraLine("Clip", "soon"))
    @Test fun noKind() = assertEquals("Video  ·  Dec 2023", osExtraLine(" ", "2023-12-31"))
}
