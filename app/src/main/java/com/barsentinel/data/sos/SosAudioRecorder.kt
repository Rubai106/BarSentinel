package com.barsentinel.data.sos

import android.media.MediaRecorder
import com.barsentinel.domain.sos.AudioRecording
import java.io.File

/**
 * Thin MediaRecorder wrapper for SOS audio (completion build, job-list #13).
 * Audio only — no video in this pass — and it records only while a
 * confirmed SOS is running; the ViewModel owns that rule.
 *
 * Format choice: MPEG-4 container with AAC audio
 * (MediaRecorder.OutputFormat.MPEG_4 + MediaRecorder.AudioEncoder.AAC),
 * saved with a .m4a extension. It is the standard Android pairing for
 * voice recording: small files, hardware-accelerated on every Android
 * phone, and playable on any Android phone and in the vault. The caller
 * supplies the output file; this wrapper never picks a path itself.
 *
 * Every MediaRecorder call is guarded: a start or stop that throws (no
 * mic, mic busy, file gone) returns false/null instead of crashing SOS.
 */
class SosAudioRecorder {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var autoStoppedFile: File? = null

    /** True while the microphone is recording. */
    var isRecording: Boolean = false
        private set

    /** Starts recording into [outputFile]. False if already recording or the recorder failed. */
    fun start(outputFile: File): Boolean {
        if (isRecording) return false
        autoStoppedFile = null
        val candidate = @Suppress("DEPRECATION") MediaRecorder()
        val freshRecorder = try {
            candidate.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setMaxDuration(AudioRecording.MAX_DURATION_MILLIS.toInt())
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                        // Cap reached: keep the file, release the mic.
                        autoStoppedFile = outputFile
                        runCatching { stop() }
                        releaseRecorder()
                    }
                }
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }
        } catch (_: Exception) {
            runCatching { candidate.release() }
            return false
        }
        recorder = freshRecorder
        this.outputFile = outputFile
        isRecording = true
        return true
    }

    /**
     * Stops the recording and releases the recorder. Returns the file the
     * audio was written to, or null when nothing was recording or the
     * stop itself failed (in that case the file is unusable).
     */
    fun stop(): File? {
        if (!isRecording) {
            val auto = autoStoppedFile
            autoStoppedFile = null
            return auto
        }
        val file = outputFile
        val stoppedCleanly = try {
            recorder?.stop()
            true
        } catch (_: Exception) {
            false
        }
        releaseRecorder()
        return if (stoppedCleanly) file else null
    }

    /** Releases the recorder without returning a file: the onCleared safety net. */
    fun release() {
        if (isRecording) {
            runCatching { recorder?.stop() }
        }
        releaseRecorder()
    }

    private fun releaseRecorder() {
        runCatching { recorder?.release() }
        recorder = null
        outputFile = null
        isRecording = false
    }
}
