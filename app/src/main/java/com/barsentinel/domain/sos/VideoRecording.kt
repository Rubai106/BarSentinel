package com.barsentinel.domain.sos

/**
 * SOS video recording state (finish-everything build, job-list #13).
 * Pure Kotlin — no Android imports — so the rules run as plain unit
 * tests, the same way SosMachine and AudioRecording do.
 *
 * Recording is only ever started from a confirmed SOS: [start] takes
 * the confirmation as a parameter and refuses anything else, so no
 * code path can record outside SOS. Video only — the audio track lives
 * in the separate SOS audio recording (see AudioRecording), so this
 * video carries no audio and the two recorders never fight over the
 * microphone.
 *
 * The recording stops on user stop, on SOS cancel, or on envelope
 * close; the caller passes the reason. A cancelled SOS discards the
 * video: cancelling records nothing, the same rule as the texts and
 * the audio.
 */
enum class VideoRecordingState {
    IDLE,
    RECORDING,
    STOPPED
}

enum class VideoStopReason {
    USER_STOP,
    SOS_CANCELLED,
    ENVELOPE_CLOSED
}

class VideoRecording {

    var state: VideoRecordingState = VideoRecordingState.IDLE
        private set

    /** The vault file name for this recording, or null before [start]. */
    var fileName: String? = null
        private set

    /** When this recording started, or null before [start]. */
    var startedAtEpochMillis: Long? = null
        private set

    /**
     * Starts recording. Only from IDLE and only when [sosConfirmed] is
     * true — a confirmed SOS is the only thing that may start video.
     * False otherwise, and nothing changes.
     */
    fun start(
        sosConfirmed: Boolean,
        envelopeId: String,
        nowEpochMillis: Long,
        nonce: String
    ): Boolean {
        if (!sosConfirmed) return false
        if (state != VideoRecordingState.IDLE) return false
        state = VideoRecordingState.RECORDING
        startedAtEpochMillis = nowEpochMillis
        fileName = videoFileName(envelopeId, nowEpochMillis, nonce)
        return true
    }

    /** Stops a running recording. False unless currently RECORDING. */
    fun stop(reason: VideoStopReason): Boolean {
        if (state != VideoRecordingState.RECORDING) return false
        state = VideoRecordingState.STOPPED
        return true
    }

    /**
     * True when a stopped recording should be kept in the vault. A
     * cancelled SOS is discarded; a user stop or an envelope close is
     * saved like any other vault evidence.
     */
    fun shouldSave(reason: VideoStopReason): Boolean =
        reason != VideoStopReason.SOS_CANCELLED

    /** STOPPED -> IDLE, so a fresh SOS can record again. False otherwise. */
    fun reset(): Boolean {
        if (state != VideoRecordingState.STOPPED) return false
        state = VideoRecordingState.IDLE
        fileName = null
        startedAtEpochMillis = null
        return true
    }

    companion object {
        /** Hard cap so a forgotten SOS recording cannot fill the phone. */
        const val MAX_DURATION_MILLIS = 30 * 60_000L

        /** Vault extension for SOS video: MPEG-4 video, no audio track (see SosVideoRecorder). */
        const val VIDEO_EXTENSION = "mp4"

        /**
         * One file name per SOS event: the envelope, the start time and a
         * caller-supplied nonce (a short random id) together make two
         * recordings of the same envelope in the same millisecond
         * different files, and the same inputs always give the same name.
         */
        fun videoFileName(
            envelopeId: String,
            startedAtEpochMillis: Long,
            nonce: String
        ): String = "sos-video-$envelopeId-$startedAtEpochMillis-$nonce.$VIDEO_EXTENSION"
    }
}
