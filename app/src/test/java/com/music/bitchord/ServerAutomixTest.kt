package com.music.bitchord

import com.music.bitchord.playback.smart.EnergySample
import com.music.bitchord.playback.smart.ServerAutomix
import com.music.bitchord.playback.smart.TrackAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAutomixTest {

    private val goodJson = """
        {
          "version": 1,
          "track_id": "abc123",
          "duration": 200.0,
          "bpm": 120.0,
          "beat_confidence": 0.9,
          "beats": [0.5, 1.0, 1.5, 2.0, 150.0, 150.5, 151.0, 151.5],
          "downbeats": [0.5, 2.0, 150.0],
          "sections": [{"start": 0.0, "label": "intro"}, {"start": 30.0, "label": "verse"}],
          "key": "C major",
          "key_confidence": 0.8,
          "intro_end": 12.0,
          "content_end": 198.0,
          "mix_in": 0.5,
          "mix_out": 190.0,
          "mix_out_candidates": [{"time": 190.0, "score": 0.9, "type": "phrase"}],
          "energy_curve": [{"time": 0.0, "energy": 0.2}, {"time": 100.0, "energy": 0.8}],
          "vocal_activity": [0.1, 0.9],
          "vocal_probability": 0.7,
          "vocal_segments": [{"start": 10.0, "end": 14.0, "mean": 0.9}],
          "phrases": [{"time": 30.0, "bar": 16, "strength": 1.0}],
          "key_detail": {"key": "C", "mode": "major", "camelot": "8B"},
          "unknown_future_field": {"anything": true}
        }
    """.trimIndent()

    @Test
    fun `parses a version 1 analysis into planner inputs`() {
        val analysis = ServerAutomix.parse(goodJson, "abc123")!!
        assertTrue(analysis.isUsable)
        assertEquals(120.0, analysis.bpm, 0.001)
        assertEquals(0.5, analysis.beatInterval, 0.001)
        assertEquals(listOf(0.5, 2.0, 150.0), analysis.downbeats)
        assertEquals(listOf(0.0, 30.0), analysis.phraseBoundaries)
        assertEquals("C major", analysis.key)
        assertEquals(190.0, analysis.mixOutTime, 0.001)
        assertEquals(1, analysis.mixOutCandidates.size)
        assertEquals(2, analysis.vocalActivityMask.size)
        assertEquals(4, analysis.headBeats!!.beats.size)
        assertEquals(4, analysis.tailBeats!!.beats.size)
        assertEquals(1, analysis.vocalWindows.size)
        assertEquals(10.0, analysis.vocalWindows[0].startTime, 0.001)
        assertEquals(4, analysis.vocalWindows[0].values.size)
    }

    @Test
    fun `lookup distinguishes cache miss from sleeping server`() {
        val analysis = ServerAutomix.parse(goodJson, "abc123")!!
        assertTrue(ServerAutomix.lookupForCode(200, analysis) is ServerAutomix.Lookup.Hit)
        assertEquals(ServerAutomix.Lookup.Miss, ServerAutomix.lookupForCode(404, null))
        // A sleeping free host / bad answer must not trigger a blind upload.
        assertEquals(ServerAutomix.Lookup.Failed, ServerAutomix.lookupForCode(503, null))
        assertEquals(ServerAutomix.Lookup.Failed, ServerAutomix.lookupForCode(200, null))
    }

    @Test
    fun `rejects wrong version, wrong track, and junk`() {
        assertNull(ServerAutomix.parse(goodJson.replace("\"version\": 1", "\"version\": 2"), "abc123"))
        assertNull(ServerAutomix.parse(goodJson, "other-track"))
        assertNull(ServerAutomix.parse("not json", "abc123"))
        assertNull(ServerAutomix.parse("""{"version":1,"track_id":"abc123"}""", "abc123"))
        assertNull(
            ServerAutomix.parse(
                """{"version":1,"track_id":"abc123","bpm":900}""",
                "abc123",
            ),
        )
    }

    @Test
    fun `merge keeps server evidence and fills gaps from the phone`() {
        val server = ServerAutomix.parse(goodJson, "abc123")!!
        val local = TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            trackId = "abc123",
            duration = 200.0,
            bpm = 118.0,
            beatConfidence = 0.6,
            lowEnergyCurve = listOf(EnergySample(0.0, 0.3)),
            outroStartTime = 185.0,
        )
        val merged = ServerAutomix.merge(server, local)
        assertEquals(120.0, merged.bpm, 0.001)
        assertEquals(1, merged.lowEnergyCurve.size)
        assertEquals(185.0, merged.outroStartTime, 0.001)
        // No usable local result: server stands alone.
        assertEquals(server, ServerAutomix.merge(server, null))
        assertEquals(server, ServerAutomix.merge(server, TrackAnalysis(trackId = "abc123")))
    }

    @Test
    fun `nothing is fetched while disabled or without a server`() {
        assertEquals(
            ServerAutomix.Decision.DISABLED,
            ServerAutomix.decide(false, "https://example.com", null, 0),
        )
        assertEquals(
            ServerAutomix.Decision.NO_SERVER_URL,
            ServerAutomix.decide(true, "", null, 0),
        )
        assertEquals(
            ServerAutomix.Decision.NO_SERVER_URL,
            ServerAutomix.decide(true, "not a url", null, 0),
        )
        assertEquals(
            ServerAutomix.Decision.FETCH,
            ServerAutomix.decide(true, "https://example.com/", null, 0),
        )
        assertEquals(
            ServerAutomix.Decision.RECENTLY_TRIED,
            ServerAutomix.decide(true, "https://example.com", 1_000, 2_000),
        )
    }

    @Test
    fun `audio uploads only when enabled, unmetered, and within the cap`() {
        assertTrue(ServerAutomix.mayUpload(true, metered = false, audioBytes = 1_000_000))
        assertFalse(ServerAutomix.mayUpload(false, metered = false, audioBytes = 1_000_000))
        assertFalse(ServerAutomix.mayUpload(true, metered = true, audioBytes = 1_000_000))
        assertFalse(ServerAutomix.mayUpload(true, metered = null, audioBytes = 1_000_000))
        assertFalse(
            ServerAutomix.mayUpload(true, metered = false, audioBytes = ServerAutomix.MAX_UPLOAD_BYTES + 1),
        )
    }

    @Test
    fun `base url normalization accepts https only`() {
        assertEquals("https://example.com", ServerAutomix.normalizeBaseUrl(" https://example.com/ "))
        assertNull(ServerAutomix.normalizeBaseUrl("http://192.168.1.10:8000"))
        assertNull(ServerAutomix.normalizeBaseUrl("ftp://example.com"))
        assertNull(ServerAutomix.normalizeBaseUrl("example.com"))
        assertNull(ServerAutomix.normalizeBaseUrl(""))
    }
}
