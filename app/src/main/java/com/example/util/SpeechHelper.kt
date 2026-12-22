package com.example.util

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.model.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class SpeechHelper(context: Context) {
    private val appContext = context.applicationContext

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private fun initTts() {
        if (textToSpeech != null) return
        runCatching {
            textToSpeech = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        _speakingMessageId.value = null
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _speakingMessageId.value = null
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _speakingMessageId.value = null
                    }
                })
            }
        }
    }

    fun startListening(
        language: AppLanguage,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError("UNAVAILABLE")
            return
        }
        stopListening()
        runCatching {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        _rmsLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                    }
                    override fun onError(error: Int) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_CLIENT) {
                            onError("CODE_$error")
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull().orEmpty().trim()
                        if (text.isNotEmpty()) onFinalResult(text)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull().orEmpty()
                        if (text.isNotEmpty()) onPartialResult(text)
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocale)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _isListening.value = true
            speechRecognizer?.startListening(intent)
        }.onFailure {
            _isListening.value = false
            onError("UNAVAILABLE")
        }
    }

    fun stopListening() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    /**
     * Returns true if playback started, or false if TTS is unavailable.
     * Second Boolean in Pair indicates whether a Kazakh fallback voice was used.
     */
    fun speak(messageId: String, rawText: String, language: AppLanguage): Pair<Boolean, Boolean> {
        initTts()
        val tts = textToSpeech ?: return false to false
        if (!ttsReady) return false to false

        if (_speakingMessageId.value == messageId) {
            stopSpeaking()
            return true to false
        }

        val cleaned = stripMarkdownForSpeech(rawText)
        if (cleaned.isBlank()) return false to false

        var usedKazakhFallback = false
        val targetLocale = when (language) {
            AppLanguage.KAZAKH -> Locale.forLanguageTag("kk-KZ")
            AppLanguage.RUSSIAN -> Locale.forLanguageTag("ru-RU")
            AppLanguage.ENGLISH -> Locale.US
        }

        val availability = tts.isLanguageAvailable(targetLocale)
        when {
            availability >= TextToSpeech.LANG_AVAILABLE -> tts.language = targetLocale
            language == AppLanguage.KAZAKH -> {
                // Fallback to Russian voice if device lacks Kazakh TTS pack
                val ru = Locale.forLanguageTag("ru-RU")
                if (tts.isLanguageAvailable(ru) >= TextToSpeech.LANG_AVAILABLE) {
                    tts.language = ru
                } else {
                    tts.language = Locale.getDefault()
                }
                usedKazakhFallback = true
            }
            else -> tts.language = Locale.getDefault()
        }

        _speakingMessageId.value = messageId
        val utteranceId = UUID.randomUUID().toString()
        val result = tts.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            _speakingMessageId.value = null
            return false to false
        }
        return true to usedKazakhFallback
    }

    fun stopSpeaking() {
        runCatching { textToSpeech?.stop() }
        _speakingMessageId.value = null
    }

    fun release() {
        stopListening()
        stopSpeaking()
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        ttsReady = false
    }

    private fun stripMarkdownForSpeech(markdown: String): String {
        return markdown
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("__([^_]+)__"), "$1")
            .replace(Regex("(?m)^#{1,6}\\s+"), "")
            .replace(Regex("(?m)^[-*+]\\s+"), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(3500)
    }
}
