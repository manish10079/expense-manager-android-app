package com.mknlabs.expensetracker.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Records the microphone to a compressed m4a (AAC) file for the Groq Whisper fallback
 * when Android's SpeechRecognizer fails. The file lives in the cache dir and is deleted
 * after upload.
 */
@Singleton
class VoiceAudioRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun start(): Boolean {
        cancel()
        val file = File(context.cacheDir, "voice_fallback_${System.currentTimeMillis()}.m4a")
        val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        return try {
            created.setAudioSource(MediaRecorder.AudioSource.MIC)
            created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            created.setAudioSamplingRate(16000)
            created.setAudioEncodingBitRate(32000)
            created.setOutputFile(file.absolutePath)
            created.prepare()
            created.start()
            recorder = created
            outputFile = file
            true
        } catch (error: Exception) {
            Log.e(TAG, "Failed to start fallback recording", error)
            runCatching { created.release() }
            runCatching { file.delete() }
            false
        }
    }

    /** Stops recording and returns the audio file, or null when nothing was recorded. */
    fun stop(): File? {
        val active = recorder ?: return null
        val file = outputFile
        recorder = null
        outputFile = null
        return try {
            active.stop()
            active.release()
            file?.takeIf { it.exists() && it.length() > 0 }
        } catch (error: Exception) {
            Log.e(TAG, "Failed to stop fallback recording", error)
            runCatching { active.release() }
            runCatching { file?.delete() }
            null
        }
    }

    fun cancel() {
        val active = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        runCatching { active?.reset() }
        runCatching { active?.release() }
        runCatching { file?.delete() }
    }

    private companion object {
        const val TAG = "VoiceAudioRecorder"
    }
}
