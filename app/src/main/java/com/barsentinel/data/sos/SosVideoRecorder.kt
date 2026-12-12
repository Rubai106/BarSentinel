package com.barsentinel.data.sos

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Thin CameraX VideoCapture wrapper for SOS video (finish-everything
 * build, job-list #13). Video only — no audio track: the SOS audio
 * recorder (SosAudioRecorder) already holds the microphone, and a
 * second audio capture would fight it. The video is the picture; the
 * .m4a is the sound. It records only while a confirmed SOS is
 * running; the ViewModel owns that rule.
 *
 * Format choice: MPEG-4 container (.mp4), SD quality so the file
 * stays small on a phone that may be low on storage mid-emergency.
 * The caller supplies the output file; this wrapper never picks a
 * path itself. No preview: the SOS screen shows a recording
 * indicator instead, so there is no PreviewView lifecycle to manage.
 *
 * Every CameraX call is guarded, the way SosAudioRecorder guards
 * MediaRecorder calls: a start or stop that throws (no camera,
 * camera busy, file gone) returns false/null instead of crashing SOS.
 *
 * Call [start] and [stop] from the main thread: CameraX binding must
 * happen there, and the ViewModel always calls from viewModelScope.
 */
class SosVideoRecorder {

    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var outputFile: File? = null
    private var startDeferred: CompletableDeferred<Boolean>? = null
    private var finalizeDeferred: CompletableDeferred<Boolean>? = null
    /** Set by release() to abort a start still in flight. */
    @Volatile private var startCancelled = false
    @Volatile private var startInFlight = false

    /** True while the camera is recording video. */
    var isRecording: Boolean = false
        private set

    /**
     * Binds VideoCapture to [lifecycleOwner] and starts recording into
     * [outputFile]. True once recording has actually started, false if
     * already recording, if the camera could not be bound, or if the
     * recording did not start in time.
     */
    suspend fun start(
        lifecycleOwner: LifecycleOwner,
        outputFile: File,
        context: Context
    ): Boolean {
        if (isRecording || startInFlight) return false
        startInFlight = true
        startCancelled = false
        try {
            return startInternal(lifecycleOwner, outputFile, context)
        } finally {
            startInFlight = false
        }
    }

    private suspend fun startInternal(
        lifecycleOwner: LifecycleOwner,
        outputFile: File,
        context: Context
    ): Boolean {
        val provider = try {
            awaitCameraProvider(context)
        } catch (_: Exception) {
            return false
        }
        val capture = try {
            VideoCapture.withOutput(
                Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(
                            Quality.SD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                        )
                    )
                    .build()
            )
        } catch (_: Exception) {
            return false
        }
        // Back camera first; a phone with only a front camera still
        // records instead of failing SOS video outright.
        val bound = try {
            provider.bindToLifecycle(
                lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, capture
            )
            true
        } catch (_: Exception) {
            try {
                provider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, capture
                )
                true
            } catch (_: Exception) {
                false
            }
        }
        if (!bound || startCancelled) {
            unbind(provider)
            releaseState()
            return false
        }
        val started = CompletableDeferred<Boolean>()
        val finalized = CompletableDeferred<Boolean>()
        startDeferred = started
        finalizeDeferred = finalized
        val pendingRecording = try {
            capture.output.prepareRecording(
                context,
                FileOutputOptions.Builder(outputFile).build()
            )
        } catch (_: Exception) {
            unbind(provider)
            releaseState()
            return false
        }
        val activeRecording = try {
            // No withAudioEnabled(): the SOS audio recorder owns the
            // microphone. This video is picture only.
            pendingRecording.start(ContextCompat.getMainExecutor(context)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> started.complete(true)
                    is VideoRecordEvent.Finalize -> {
                        if (!started.isCompleted) started.complete(false)
                        finalized.complete(
                            event.error == VideoRecordEvent.Finalize.ERROR_NONE
                        )
                        isRecording = false
                    }
                    else -> Unit
                }
            }
        } catch (_: Exception) {
            unbind(provider)
            releaseState()
            return false
        }
        val recordingStarted = withTimeoutOrNull(START_TIMEOUT_MILLIS) {
            started.await()
        } == true
        if (!recordingStarted || startCancelled) {
            // Stop and wait (bounded) for finalize before unbinding, so
            // nothing is still writing when the caller deletes the file.
            runCatching { activeRecording.stop() }
            withTimeoutOrNull(STOP_TIMEOUT_MILLIS) { finalized.await() }
            unbind(provider)
            releaseState()
            return false
        }
        cameraProvider = provider
        videoCapture = capture
        recording = activeRecording
        this.outputFile = outputFile
        isRecording = true
        return true
    }

    /**
     * Stops the recording and unbinds the camera. Returns the file the
     * video was written to, or null when nothing was recording or the
     * recording did not finalize cleanly (in that case the file is
     * unusable).
     */
    suspend fun stop(): File? {
        if (!isRecording) return null
        val file = outputFile
        val finalized = finalizeDeferred
        runCatching { recording?.stop() }
        val finalizedCleanly = if (finalized != null) {
            withTimeoutOrNull(STOP_TIMEOUT_MILLIS) { finalized.await() } == true
        } else {
            false
        }
        val provider = cameraProvider
        if (provider != null) unbind(provider)
        releaseState()
        return if (finalizedCleanly) file else null
    }

    /**
     * Stops recording without returning a file: the onCleared safety
     * net. Also cancels a start still in flight, so the camera can
     * never begin recording after the screen is gone.
     */
    fun release() {
        startCancelled = true
        if (isRecording) {
            runCatching { recording?.stop() }
        }
        val provider = cameraProvider
        if (provider != null) unbind(provider)
        releaseState()
    }

    private fun releaseState() {
        recording = null
        videoCapture = null
        cameraProvider = null
        outputFile = null
        startDeferred = null
        finalizeDeferred = null
        isRecording = false
    }

    private fun unbind(provider: ProcessCameraProvider) {
        runCatching { provider.unbindAll() }
    }

    private suspend fun awaitCameraProvider(
        context: Context
    ): ProcessCameraProvider = suspendCoroutine { continuation ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    continuation.resume(future.get())
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    companion object {
        private const val START_TIMEOUT_MILLIS = 10_000L
        private const val STOP_TIMEOUT_MILLIS = 10_000L
    }
}
