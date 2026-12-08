package com.barsentinel.domain.sos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SOS audio recording state tests. Pure Kotlin, no Android — the machine
 * takes SOS confirmation as a parameter, so every rule is driven exactly.
 */
class AudioRecordingTest {

    private val t0 = 1_700_000_000_000L
    private val envelopeId = "env-123"

    @Test
    fun startsIdleWithNoFile() {
        val recording = AudioRecording()
        assertEquals(AudioRecordingState.IDLE, recording.state)
        assertNull(recording.fileName)
        assertNull(recording.startedAtEpochMillis)
    }

    @Test
    fun startsOnlyFromConfirmedSos() {
        val recording = AudioRecording()
        assertTrue(recording.start(sosConfirmed = true, envelopeId, t0, "abc123"))
        assertEquals(AudioRecordingState.RECORDING, recording.state)
        assertEquals(t0, recording.startedAtEpochMillis)
    }

    @Test
    fun neverRecordsOutsideSos() {
        val recording = AudioRecording()
        assertFalse(recording.start(sosConfirmed = false, envelopeId, t0, "abc123"))
        assertEquals(AudioRecordingState.IDLE, recording.state)
        assertNull(recording.fileName)
        assertNull(recording.startedAtEpochMillis)
    }

    @Test
    fun cannotStartTwice() {
        val recording = AudioRecording()
        assertTrue(recording.start(sosConfirmed = true, envelopeId, t0, "abc123"))
        assertFalse(recording.start(sosConfirmed = true, envelopeId, t0 + 1_000L, "def456"))
        assertEquals(AudioRecordingState.RECORDING, recording.state)
        assertEquals(t0, recording.startedAtEpochMillis)
    }

    @Test
    fun stopsOnUserStop() {
        val recording = AudioRecording()
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(AudioStopReason.USER_STOP))
        assertEquals(AudioRecordingState.STOPPED, recording.state)
    }

    @Test
    fun stopsOnSosCancel() {
        val recording = AudioRecording()
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(AudioStopReason.SOS_CANCELLED))
        assertEquals(AudioRecordingState.STOPPED, recording.state)
    }

    @Test
    fun stopsOnEnvelopeClose() {
        val recording = AudioRecording()
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(AudioStopReason.ENVELOPE_CLOSED))
        assertEquals(AudioRecordingState.STOPPED, recording.state)
    }

    @Test
    fun stopOnlyWhileRecording() {
        val recording = AudioRecording()
        assertFalse(recording.stop(AudioStopReason.USER_STOP))
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertTrue(recording.stop(AudioStopReason.USER_STOP))
        assertFalse(recording.stop(AudioStopReason.USER_STOP))
    }

    @Test
    fun cancelledSosIsDiscardedAndTheRestIsSaved() {
        val recording = AudioRecording()
        assertFalse(recording.shouldSave(AudioStopReason.SOS_CANCELLED))
        assertTrue(recording.shouldSave(AudioStopReason.USER_STOP))
        assertTrue(recording.shouldSave(AudioStopReason.ENVELOPE_CLOSED))
    }

    @Test
    fun resetAllowsAFreshRecording() {
        val recording = AudioRecording()
        assertFalse(recording.reset())
        recording.start(sosConfirmed = true, envelopeId, t0, "abc123")
        assertFalse(recording.reset())
        recording.stop(AudioStopReason.USER_STOP)
        assertTrue(recording.reset())
        assertEquals(AudioRecordingState.IDLE, recording.state)
        assertNull(recording.fileName)
        assertTrue(recording.start(sosConfirmed = true, envelopeId, t0 + 60_000L, "xyz789"))
    }

    @Test
    fun fileNameIsUniquePerSosEvent() {
        val first = AudioRecording.audioFileName(envelopeId, t0, "abc123")
        val otherNonce = AudioRecording.audioFileName(envelopeId, t0, "def456")
        val otherTime = AudioRecording.audioFileName(envelopeId, t0 + 1_000L, "abc123")
        val otherEnvelope = AudioRecording.audioFileName("env-456", t0, "abc123")
        assertNotEquals(first, otherNonce)
        assertNotEquals(first, otherTime)
        assertNotEquals(first, otherEnvelope)
        assertEquals(first, AudioRecording.audioFileName(envelopeId, t0, "abc123"))
    }

    @Test
    fun fileNameCarriesEnvelopeStartAndAudioExtension() {
        val name = AudioRecording.audioFileName(envelopeId, t0, "abc123")
        assertTrue(name.startsWith("sos-audio-$envelopeId-$t0-abc123."))
        assertTrue(name.endsWith(".${AudioRecording.AUDIO_EXTENSION}"))
    }
}
