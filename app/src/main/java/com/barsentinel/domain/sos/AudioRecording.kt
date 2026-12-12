package com.barsentinel.domain.sos

/**
 * SOS audio recording state (completion build, job-list #13). Pure Kotlin —
 * no Android imports — so the rules run as plain unit tests, the same way
 * SosMachine does.
 *
 * Recording is only ever started from a confirmed SOS: [start] takes the
 * confirmation as a parameter and refuses anything else, so no code path
 * can record outside SOS. Audio only — no video in this pass.
 *
 * The recording stops on user stop, on SOS cancel, or on envelope close;
 * the caller passes the reason. A cancelled SOS discards the audio:
 * cancelling records nothing, the same rule as the texts.
 */
enum class AudioRecordingState {
    IDLE,
    RECORDING,
    STOPPED
}

enum class AudioStopReason {
    USER_STOP,
    SOS_CANCELLED,
    ENVELOPE_CLOSED
}

class AudioRecording {

    var state: AudioRecordingState = AudioRecordingState.IDLE
        private set

    /** The vault file name for this recording, or null before [start]. */
    var fileName: String? = null
        private set

    /** When this recording started, or null before [start]. */
    var startedAtEpochMillis: Long? = null
        private set

    /**
     * Starts recording. Only from IDLE and only when [sosConfirmed] is
     * true — a confirmed SOS is the only thing that may start audio.
     * False otherwise, and nothing changes.
     */
    fun start(
        sosConfirmed: Boolean,
        envelopeId: String,
        nowEpochMillis: Long,
        nonce: String
    ): Boolean {
        if (!sosConfirmed) return false
        if (state != AudioRecordingState.IDLE) return false
        state = AudioRecordingState.RECORDING
        startedAtEpochMillis = nowEpochMillis
        fileName = audioFileName(envelopeId, nowEpochMillis, nonce)
        return true
    }

    /** Stops a running recording. False unless currently RECORDING. */
    fun stop(reason: AudioStopReason): Boolean {
        if (state != AudioRecordingState.RECORDING) return false
        state = AudioRecordingState.STOPPED
        return true
    }

    /**
     * True when a stopped recording should be kept in the vault. A
     * cancelled SOS is discarded; a user stop or an envelope close is
     * saved like any other vault evidence.
     */
    fun shouldSave(reason: AudioStopReason): Boolean =
        reason != AudioStopReason.SOS_CANCELLED

    /** STOPPED -> IDLE, so a fresh SOS can record again. False otherwise. */
    fun reset(): Boolean {
        if (state != AudioRecordingState.STOPPED) return false
        state = AudioRecordingState.IDLE
        fileName = null
        startedAtEpochMillis = null
        return true
    }

    companion object {
        /** Hard cap so a forgotten SOS recording cannot fill the phone. */
        const val MAX_DURATION_MILLIS = 30 * 60_000L

        /** Vault extension for SOS audio: MPEG-4 with AAC (see SosAudioRecorder). */
        const val AUDIO_EXTENSION = "m4a"

        /**
         * One file name per SOS event: the envelope, the start time and a
         * caller-supplied nonce (a short random id) together make two
         * recordings of the same envelope in the same millisecond
         * different files, and the same inputs always give the same name.
         */
        fun audioFileName(
            envelopeId: String,
            startedAtEpochMillis: Long,
            nonce: String
        ): String = "sos-audio-$envelopeId-$startedAtEpochMillis-$nonce.$AUDIO_EXTENSION"
    }
}
