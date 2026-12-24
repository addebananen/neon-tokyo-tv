package com.lumera.app.remote_input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleUploadTest {
    private val srt = "1\r\n00:00:01,000 --> 00:00:03,500\r\nHej där\r\n"

    @Test
    fun `an srt, a vtt and an ass are told apart by what they hold`() {
        assertEquals("srt", SubtitleUploadServer.subtitleKind("Dune.srt", srt))
        assertEquals("srt", SubtitleUploadServer.subtitleKind("download", srt))
        assertEquals("vtt", SubtitleUploadServer.subtitleKind("x.txt", "WEBVTT\n\n00:01.000 --> 00:03.000\nHi"))
        assertEquals("ass", SubtitleUploadServer.subtitleKind("x", "[Script Info]\nTitle: x\n"))
        assertNull(SubtitleUploadServer.subtitleKind("photo.jpg", "not subtitles at all"))
    }

    @Test
    fun `utf-8 stays, windows-1252 becomes words, the mark goes`() {
        assertEquals("Hej där", SubtitleUploadServer.decode("Hej där".toByteArray(Charsets.UTF_8)))
        assertEquals("Hej där", SubtitleUploadServer.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Hej där".toByteArray(Charsets.UTF_8)))
        assertEquals("Hej där", SubtitleUploadServer.decode("Hej där".toByteArray(charset("windows-1252"))))
    }

    @Test
    fun `the file's name gives its language`() {
        assertEquals("sv", SubtitleUploadServer.languageOf("Dune.Part.Two.2024.sv.srt"))
        assertEquals("sv", SubtitleUploadServer.languageOf("Dune Swedish.srt"))
        assertEquals("en", SubtitleUploadServer.languageOf("Dune.2021.1080p.eng.srt"))
        assertNull(SubtitleUploadServer.languageOf("Dune.2021.1080p.srt"))
    }
}
