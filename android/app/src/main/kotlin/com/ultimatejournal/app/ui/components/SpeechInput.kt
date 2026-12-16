package com.ultimatejournal.app.ui.components

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Thin wrapper over the platform SpeechRecognizer (prefers on-device). Use from the main thread. */
class SpeechInput(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun listen(onText: (String) -> Unit, onEnd: () -> Unit) {
        cancel()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let(onText)
                finish(r, onEnd)
            }
            override fun onError(error: Int) = finish(r, onEnd)
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            },
        )
    }

    private fun finish(r: SpeechRecognizer, onEnd: () -> Unit) {
        if (recognizer === r) recognizer = null
        r.destroy()
        onEnd()
    }

    /**
     * User tapped stop: end the audio but keep the recognizer, so what was said still arrives in onResults
     * (onResults/onError then destroy it via finish).
     */
    fun stop() {
        recognizer?.stopListening()
    }

    /** Leaving the screen: drop the recognizer immediately; pending results are discarded. */
    fun cancel() {
        recognizer?.destroy()
        recognizer = null
    }
}
