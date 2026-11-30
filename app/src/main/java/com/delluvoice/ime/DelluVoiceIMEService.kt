package com.delluvoice.ime

import android.Manifest
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * DELLU VOICE Custom Android InputMethodService (IME)
 * Supports voice typing across WhatsApp, Instagram, Telegram, Gmail, and any Android EditText.
 */
class DelluVoiceIMEService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var speechManager: SpeechEngineManager
    private lateinit var aiClient: AiWritingClient

    private var rootView: View? = null
    private var statusLabel: TextView? = null
    private var micButton: ImageButton? = null
    private var langToggleButton: Button? = null

    private var isListening = false
    private var isShifted = false
    private var activeLanguageCode = "te-IN" // Cycles: te-IN -> en-IN -> hi-IN -> auto
    private val languageOrder = listOf("te-IN", "en-IN", "hi-IN", "auto")

    override fun onCreate() {
        super.onCreate()
        speechManager = SpeechEngineManager(applicationContext)
        aiClient = AiWritingClient()
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.keyboard_dellu_voice, null)
        rootView = view
        statusLabel = view.findViewById(R.id.tvVoiceStatus)
        micButton = view.findViewById(R.id.btnGoldMic)
        langToggleButton = view.findViewById(R.id.btnLangCycle)

        setupMicrophoneTrigger()
        setupLanguageCycle()
        setupAiActionStrip(view)
        setupQwertyKeys(view)

        updateLanguageBadge()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!hasMicrophonePermission()) {
            statusLabel?.text = "Tap mic to enable microphone permission"
        } else {
            statusLabel?.text = "DELLU VOICE Ready · Offline & Online"
        }
    }

    private fun setupMicrophoneTrigger() {
        micButton?.setOnClickListener { button ->
            performTactileFeedback(button)
            if (!hasMicrophonePermission()) {
                statusLabel?.text = "Open DELLU VOICE app to grant Microphone permission"
                return@setOnClickListener
            }

            if (isListening) {
                stopVoiceTyping()
            } else {
                startVoiceTyping()
            }
        }
    }

    private fun startVoiceTyping() {
        isListening = true
        micButton?.isSelected = true
        statusLabel?.text = "Listening (${displayLang(activeLanguageCode)})..."

        speechManager.startListening(
            languageCode = activeLanguageCode,
            preferOfflineVosk = true,
            onPartialResult = { partial ->
                currentInputConnection?.setComposingText(partial, 1)
            },
            onFinalResult = { finalText ->
                if (finalText.isNotBlank()) {
                    currentInputConnection?.finishComposingText()
                    currentInputConnection?.commitText("$finalText ", 1)
                }
                statusLabel?.text = "Inserted · Tap mic to speak again"
            },
            onError = { errorMsg ->
                isListening = false
                micButton?.isSelected = false
                statusLabel?.text = errorMsg
            }
        )
    }

    private fun stopVoiceTyping() {
        isListening = false
        micButton?.isSelected = false
        speechManager.stopListening()
        currentInputConnection?.finishComposingText()
        statusLabel?.text = "DELLU VOICE Ready"
    }

    private fun setupLanguageCycle() {
        langToggleButton?.setOnClickListener { btn ->
            performTactileFeedback(btn)
            val nextIdx = (languageOrder.indexOf(activeLanguageCode) + 1) % languageOrder.size
            activeLanguageCode = languageOrder[nextIdx]
            updateLanguageBadge()
            if (isListening) {
                stopVoiceTyping()
                startVoiceTyping()
            }
        }
    }

    private fun setupAiActionStrip(view: View) {
        view.findViewById<Button>(R.id.btnAiGrammar)?.setOnClickListener {
            transformCurrentInput("grammar")
        }
        view.findViewById<Button>(R.id.btnAiPro)?.setOnClickListener {
            transformCurrentInput("professional")
        }
        view.findViewById<Button>(R.id.btnAiWhatsApp)?.setOnClickListener {
            transformCurrentInput("whatsapp")
        }
        view.findViewById<Button>(R.id.btnAiTranslate)?.setOnClickListener {
            val target = if (activeLanguageCode == "te-IN") "en" else "te"
            transformCurrentInput("translate", target)
        }
    }

    private fun transformCurrentInput(action: String, targetLang: String = "en") {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1500, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(500, 0)?.toString().orEmpty()
        val fullText = (before + after).trim()

        if (fullText.isEmpty()) {
            statusLabel?.text = "Type or speak text first"
            return
        }

        statusLabel?.text = "Refining text..."
        serviceScope.launch {
            val result = aiClient.transformText(fullText, action, targetLang)
            result.onSuccess { updated ->
                ic.beginBatchEdit()
                ic.deleteSurroundingText(before.length, after.length)
                ic.commitText(updated, 1)
                ic.endBatchEdit()
                statusLabel?.text = "Updated"
            }.onFailure {
                // Deterministic offline punctuation cleanup fallback
                if (action == "grammar") {
                    val localCleaned = aiClient.localOfflineCleanup(fullText)
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(before.length, after.length)
                    ic.commitText(localCleaned, 1)
                    ic.endBatchEdit()
                    statusLabel?.text = "Applied offline cleanup"
                } else {
                    statusLabel?.text = "Offline: Connect internet for AI rewrite"
                }
            }
        }
    }

    private fun setupQwertyKeys(view: View) {
        val container = view.findViewById<LinearLayout>(R.id.qwertyContainer) ?: return
        val rows = listOf(
            listOf("q","w","e","r","t","y","u","i","o","p"),
            listOf("a","s","d","f","g","h","j","k","l"),
            listOf("SHIFT","z","x","c","v","b","n","m","DEL"),
            listOf(",","SPACE",".","ENTER")
        )

        rows.forEach { rowKeys ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            rowKeys.forEach { keyCode ->
                val keyBtn = Button(this).apply {
                    text = when (keyCode) {
                        "SPACE" -> "DELLU VOICE (${displayLang(activeLanguageCode)})"
                        "SHIFT" -> "⇧"
                        "DEL" -> "⌫"
                        "ENTER" -> "↵"
                        else -> if (isShifted) keyCode.uppercase() else keyCode
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        resources.getDimensionPixelSize(R.dimen.key_height),
                        if (keyCode == "SPACE") 4.2f else if (keyCode in listOf("SHIFT", "DEL", "ENTER")) 1.5f else 1f
                    ).apply { setMargins(4, 5, 4, 5) }
                    setOnClickListener {
                        performTactileFeedback(it)
                        handleVirtualKey(keyCode)
                    }
                }
                rowLayout.addView(keyBtn)
            }
            container.addView(rowLayout)
        }
    }

    private fun handleVirtualKey(key: String) {
        val ic = currentInputConnection ?: return
        when (key) {
            "DEL" -> ic.deleteSurroundingText(1, 0)
            "SPACE" -> ic.commitText(" ", 1)
            "ENTER" -> ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            "SHIFT" -> isShifted = !isShifted
            else -> {
                val out = if (isShifted) key.uppercase() else key
                ic.commitText(out, 1)
                if (isShifted) isShifted = false
            }
        }
    }

    private fun updateLanguageBadge() {
        langToggleButton?.text = displayLang(activeLanguageCode)
    }

    private fun displayLang(code: String): String = when (code) {
        "te-IN" -> "తెలుగు"
        "en-IN" -> "ENG"
        "hi-IN" -> "हिन्दी"
        else -> "AUTO"
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun performTactileFeedback(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    override fun onDestroy() {
        speechManager.release()
        serviceScope.cancel()
        super.onDestroy()
    }
}
