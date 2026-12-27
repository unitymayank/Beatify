package com.music.bitchord

import com.music.bitchord.data.settings.AutomixBeatModel
import com.music.bitchord.playback.smart.AutomixModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomixModelsTest {
    @Test
    fun `beat model is the pinned final0 q8 download, not an APK asset`() {
        assertEquals("beat_this_final0_q8.onnx", AutomixModels.BEAT.fileName)
        assertEquals(23_138_816L, AutomixModels.BEAT.bytes)
        assertEquals(
            "7801f9c1adfd5ff193f37ececa3320bf1fda1ddee2bf7de341cea4c25ffd0acd",
            AutomixModels.BEAT.sha256,
        )
    }

    @Test
    fun `download is kept only when size and sha256 both match`() {
        val model = AutomixModels.BEAT
        assertTrue(model.matches(model.bytes, model.sha256))
        assertTrue(model.matches(model.bytes, model.sha256.uppercase()))
        assertFalse(model.matches(model.bytes - 1, model.sha256))
        assertFalse(model.matches(model.bytes, "0".repeat(64)))
    }

    @Test
    fun `pro model is the pinned full precision download, not an APK asset`() {
        assertEquals("beat_this_final0.onnx", AutomixModels.BEAT_PRO.fileName)
        assertEquals(83_162_700L, AutomixModels.BEAT_PRO.bytes)
        assertEquals(
            "a7e2c68b27f9db6a73416017f784ea8551a01373f4955a98db018827760c4a14",
            AutomixModels.BEAT_PRO.sha256,
        )
    }

    @Test
    fun `selected model is tried first and the old model stays as fallback`() {
        assertEquals(
            listOf(AutomixModels.BEAT_STANDARD, AutomixModels.BEAT_PRO),
            AutomixModels.beatCandidates(AutomixBeatModel.STANDARD),
        )
        assertEquals(
            listOf(AutomixModels.BEAT_PRO, AutomixModels.BEAT_STANDARD),
            AutomixModels.beatCandidates(AutomixBeatModel.PRO),
        )
    }

    @Test
    fun `fallback resolves to the other downloaded model, else nothing`() {
        // Selected missing, old model on disk: the old model stands in.
        assertEquals(
            AutomixModels.BEAT_STANDARD,
            AutomixModels.resolveBeatModel(AutomixBeatModel.PRO, setOf(AutomixModels.BEAT_STANDARD)),
        )
        assertEquals(
            AutomixModels.BEAT_PRO,
            AutomixModels.resolveBeatModel(AutomixBeatModel.STANDARD, setOf(AutomixModels.BEAT_PRO)),
        )
        // Both on disk: the selection wins.
        assertEquals(
            AutomixModels.BEAT_PRO,
            AutomixModels.resolveBeatModel(
                AutomixBeatModel.PRO,
                setOf(AutomixModels.BEAT_STANDARD, AutomixModels.BEAT_PRO),
            ),
        )
        // Neither: plain crossfades.
        assertEquals(null, AutomixModels.resolveBeatModel(AutomixBeatModel.PRO, emptySet()))
    }

    @Test
    fun `pro downloads try hugging face first, standard tries the repository first`() {
        // The Pro weights are not in the repository, so repository-first
        // meant two guaranteed 404s before every Pro download.
        assertTrue(
            AutomixModels.sources(AutomixModels.BEAT_PRO).first()
                .startsWith("https://huggingface.co/"),
        )
        assertTrue(
            AutomixModels.sources(AutomixModels.BEAT_STANDARD).first()
                .startsWith("https://raw.githubusercontent.com/"),
        )
        assertTrue(AutomixModels.sources(AutomixModels.VOCALS).none { "huggingface" in it })
    }

    @Test
    fun `a deleted or fallback-covered model is not auto-fetched back`() {
        // Deleted selected model, no fallback: stays deleted.
        assertFalse(
            AutomixModels.shouldFetchBeat(
                selectedPresent = false, fallbackPresent = false,
                suppressed = true, explicit = false,
            ),
        )
        // Selected missing but the other model is on disk: the fallback
        // covers analysis; no surprise download.
        assertFalse(
            AutomixModels.shouldFetchBeat(
                selectedPresent = false, fallbackPresent = true,
                suppressed = false, explicit = false,
            ),
        )
        // Nothing on disk and nothing deleted: auto-fetch so Automix works.
        assertTrue(
            AutomixModels.shouldFetchBeat(
                selectedPresent = false, fallbackPresent = false,
                suppressed = false, explicit = false,
            ),
        )
        // An explicit download or re-selection always fetches.
        assertTrue(
            AutomixModels.shouldFetchBeat(
                selectedPresent = false, fallbackPresent = true,
                suppressed = true, explicit = true,
            ),
        )
        // Already on disk: nothing to fetch.
        assertFalse(
            AutomixModels.shouldFetchBeat(
                selectedPresent = true, fallbackPresent = false,
                suppressed = false, explicit = true,
            ),
        )
    }

    @Test
    fun `pro runtime operators are named for the trimmed runtime rebuild`() {
        assertEquals(
            listOf("ConstantOfShape", "Equal", "Where"),
            AutomixModels.PRO_RUNTIME_OPS,
        )
    }

    @Test
    fun `download fraction is clamped for the settings row`() {
        assertEquals(0f, AutomixModels.downloadFraction(0, 100))
        assertEquals(0.5f, AutomixModels.downloadFraction(50, 100))
        assertEquals(1f, AutomixModels.downloadFraction(150, 100))
        assertEquals(0f, AutomixModels.downloadFraction(50, 0))
    }
}
