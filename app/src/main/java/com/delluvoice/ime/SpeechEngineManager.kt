package com.delluvoice.ime

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskListener
import org.vosk.android.SpeechService
import java.io.File

/**
 * Privacy-first speech recognition engine.
 * - Offline Priority: Uses installed open-source Vosk models in app filesDir/models/{lang}.
 * - Online Fallback: Uses Android system SpeechRecognizer when offline model is absent.
 * - Zero Audio Storage: Audio streams live in RAM and is never written to storage.
 */
class SpeechEngineManager(private val context: Context) {

    private var androidRecognizer: SpeechRecognizer? = null
    private var voskService: SpeechService? = null
    private var loadedModel: Model? = null

    fun startListening(
        languageCode: String,
        preferOfflineVosk: Boolean,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val modelDir = resolveVoskModelDir(languageCode)
        if (preferOfflineVosk && modelDir != null) {
            startVoskOffline(modelDir, onPartialResult, onFinalResult, onError)
        } else {
            startAndroidRecognizer(languageCode, onPartialResult, onFinalResult, onError)
        }
    }

    private fun resolveVoskModelDir(languageCode: String): File? {
        val folderName = when (languageCode) {
            "te-IN" -> "vosk-model-small-te"
            "hi-IN" -> "vosk-model-small-hi"
            else -> "vosk-model-small-en-in"
        }
        val dir = File(context.filesDir, "models/$folderName")
        return if (dir.exists() && dir.isDirectory) dir else null
    }

    private fun startVoskOffline(
        modelDir: File,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            loadedModel?.close()
            loadedModel = Model(modelDir.absolutePath)
            val recognizer = Recognizer(loadedModel, 16000.0f)
            voskService = SpeechService(recognizer, 16000.0f).apply {
                startListening(object : VoskListener {
                    override fun onPartialResult(hypothesis: String?) {
                        val partial = JSONObject(hypothesis ?: "{}").optString("partial")
                        if (partial.isNotBlank()) onPartialResult(partial)
                    }

                    override fun onResult(hypothesis: String?) {
                        val text = JSONObject(hypothesis ?: "{}").optString("text")
                        if (text.isNotBlank()) onFinalResult(text)
                    }

                    override fun onFinalResult(hypothesis: String?) {
                        val text = JSONObject(hypothesis ?: "{}").optString("text")
                        if (text.isNotBlank()) onFinalResult(text)
                    }

                    override fun onError(exception: Exception?) {
                        onError("Offline Vosk error: ${exception?.localizedMessage ?: "Unknown"}")
                    }

                    override fun onTimeout() {
                        onError("Microphone timed out")
                    }
                })
            }
        } catch (e: Exception) {
            onError("Failed to initialize offline speech model: ${e.localizedMessage}")
        }
    }

    private fun startAndroidRecognizer(
        languageCode: String,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("No speech service available. Install offline model in Keyboard Setup.")
            return
        }

        androidRecognizer?.destroy()
        androidRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    matches?.firstOrNull()?.let(onPartialResult)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    matches?.firstOrNull()?.let(onFinalResult)
                }

                override fun onError(error: Int) {
                    onError("Speech recognition error code: $error")
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (languageCode == "auto") "en-IN" else languageCode)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        androidRecognizer?.startListening(intent)
    }

    fun stopListening() {
        voskService?.stop()
        voskService = null
        androidRecognizer?.stopListening()
    }

    fun release() {
        stopListening()
        loadedModel?.close()
        loadedModel = null
        androidRecognizer?.destroy()
        androidRecognizer = null
    }
}
