package com.barsentinel.domain.sos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SOS video recording state tests. Pure Kotlin, no Android — the machine
 * takes SOS confirmation as a parameter, so every rule is driven exactly.
 * Mirrors AudioRecordingTest: the same rules, for video.
 */
class VideoRecordingTest {

    private val t0 = 1_700_000_000_000L
    private val envelopeId = "env-123"

    @Test
    fun startsIdleWithNoFile() {
        val recording = VideoRecording()
        assertEquals(VideoRecordingState.IDLE, recording.state)
        assertNull(recording.fileName)
        assertNull(recording.startedAtEpochMillis)
    }

    @Test
    fun startsOnlyFromConfirmedSos() {
        val recording = VideoRecording()
        assertTrue(recording.start(sosConfirmed = true, envelopeId, t0, "abc123"))
        assertEquals(VideoRecordingState.RECORDING, recording.state)
        assertEquals(t0, recording.startedAtEpochMillis)
    }

    @Test
    fun neverRecordsOutsideSos() {
        val recording = VideoRecording()
        assertFalse(recording.start(sosConfirmed = false, envelopeId, t0, "abc123"))
        assertEquals(VideoRecordingState.IDLE, recording.state)
        assertNull(recording.fileName)
        assertNull(recording.startedAtEpochMillis)
    }

    @Test
    fun cannotStartTwice() {
        val recording = VideoRecording()
        assertTrue(recording.start(sosConfirmed = true, envelopeId, t0, "abc123"))
        assertFalse(recording.start(sosConfirmed = true, envelopeId, t0 + 1_000L, "def456"))
        assertEquals(VideoRecordingState.RECORDING, recording.state)
        assertEquals(t0, recording.startedAtEpochMillis)
    }

    @Test
    fun stopsOnUserStop() {
        val recording = VideoRecording()
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(VideoStopReason.USER_STOP))
        assertEquals(VideoRecordingState.STOPPED, recording.state)
    }

    @Test
    fun stopsOnSosCancel() {
        val recording = VideoRecording()
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(VideoStopReason.SOS_CANCELLED))
        assertEquals(VideoRecordingState.STOPPED, recording.state)
    }

    @Test
    fun stopsOnEnvelopeClose() {
        val recording = VideoRecording()
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(VideoStopReason.ENVELOPE_CLOSED))
        assertEquals(VideoRecordingState.STOPPED, recording.state)
    }

    @Test
    fun stopOnlyWhileRecording() {
        val recording = VideoRecording()
        assertFalse(recording.stop(VideoStopReason.USER_STOP))
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(VideoStopReason.USER_STOP))
        assertFalse(recording.stop(VideoStopReason.USER_STOP))
    }

    @Test
    fun cancelledSosIsDiscardedAndTheRestIsSaved() {
        val recording = VideoRecording()
        assertFalse(recording.shouldSave(VideoStopReason.SOS_CANCELLED))
        assertTrue(recording.shouldSave(VideoStopReason.USER_STOP))
        assertTrue(recording.shouldSave(VideoStopReason.ENVELOPE_CLOSED))
    }

    @Test
    fun resetAllowsAFreshRecording() {
        val recording = VideoRecording()
        assertFalse(recording.reset())
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertFalse(recording.reset())
        recording.stop(VideoStopReason.USER_STOP)
        assertTrue(recording.reset())
        assertEquals(VideoRecordingState.IDLE, recording.state)
        assertNull(recording.fileName)
        assertTrue(recording.start(sosConfirmed = true, envelopeId, t0 + 60_000L, "xyz789"))
    }

    @Test
    fun fileNameIsUniquePerSosEvent() {
        val first = VideoRecording.videoFileName(envelopeId, t0, "abc123")
        val otherNonce = VideoRecording.videoFileName(envelopeId, t0, "def456")
        val otherTime = VideoRecording.videoFileName(envelopeId, t0 + 1_000L, "abc123")
        val otherEnvelope = VideoRecording.videoFileName("env-456", t0, "abc123")
        assertNotEquals(first, otherNonce)
        assertNotEquals(first, otherTime)
        assertNotEquals(first, otherEnvelope)
        assertEquals(first, VideoRecording.videoFileName(envelopeId, t0, "abc123"))
    }

    @Test
    fun fileNameCarriesEnvelopeStartAndVideoExtension() {
        val name = VideoRecording.videoFileName(envelopeId, t0, "abc123")
        assertTrue(name.startsWith("sos-video-$envelopeId-$t0-abc123."))
        assertTrue(name.endsWith(".${VideoRecording.VIDEO_EXTENSION}"))
    }
}
