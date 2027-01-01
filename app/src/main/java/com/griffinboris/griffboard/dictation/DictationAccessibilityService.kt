package com.griffinboris.griffboard.dictation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import com.griffinboris.griffboard.R
import com.griffinboris.griffboard.models.ModelStore
import com.griffinboris.griffboard.settings.SettingsActivity
import com.griffinboris.griffboard.settings.dp
import com.griffinboris.griffboard.voice.AudioCapture
import com.griffinboris.griffboard.voice.VoiceController
import com.griffinboris.griffboard.voice.VoiceSession
import com.griffinboris.griffboard.voice.VoiceRecorder
import com.griffinboris.griffboard.voice.WhisperTranscriber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

class DictationAccessibilityService : AccessibilityService() {
    private val scope = MainScope()
    private val session = VoiceSession()
    private var token = 0L
    private var target: InputMethod.AccessibilityInputConnection? = null
    private var sessionPackage: String? = null
    private var sessionStartTime = 0L
    private var lastPackage: String? = null
    private var resultText: String? = null
    private var panel: DictationPanel? = null
    private var bubble: FloatingMicrophone? = null
    private var foreground = false
    private val layoutChanges = Channel<Unit>(Channel.CONFLATED)
    private val textBoxLocator = TextBoxLocator { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private val idleClose: Runnable = Runnable { if (voice.state == VoiceController.State.IDLE) closePanel() }
    private val models by lazy { ModelStore(this) }
    private val preferences by lazy { DictationPreferences(this) }
    @androidx.annotation.VisibleForTesting
    internal var recorderFactory: () -> VoiceRecorder = ::AudioCapture
    private val voice: VoiceController by lazy {
        VoiceController(scope, { recorderFactory() }, WhisperTranscriber(), ::stateChanged, ::insert,
            ::showError, { progress ->
                panel?.progress(progress)
                bubble?.progress(progress)
            }, { progress ->
                panel?.progress(progress)
                bubble?.progress(progress)
            })
    }

    private fun stateChanged(state: VoiceController.State) {
        panel?.state(state)
        bubble?.state(state)
        if (state != VoiceController.State.IDLE) return
        target = null
        session.invalidate()
        layoutChanges.trySend(Unit)
        if (panel == null) stopRecordingService() else main.postDelayed(idleClose, 120_000)
    }

    private fun insert(text: String) {
        if (!session.accepts(token) || locked()) return
        val connection = target
        connection?.commitText(text, 1, null)
        if (connection != null) bubble?.inserted()
        panel?.let {
            resultText = text
            it.result(text, connection != null)
        }
    }

    private fun showError(message: String) {
        bubble?.performHapticFeedback(HapticFeedbackConstants.REJECT)
        panel?.error(message) ?: Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun locked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) { closePanel(); removeBubble(); return }
            refreshFloatingButton()
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }, RECEIVER_NOT_EXPORTED)
        scope.launch { for (change in layoutChanges) keepClearOfTextBox() }
    }

    private suspend fun keepClearOfTextBox() {
        val microphone = bubble ?: return
        // The other app answers this call, so a slow one must not block recording or the ribbon.
        val textBox = withContext(Dispatchers.IO) { textBoxLocator.locate() }
        if (textBox == null) {
            // Web pages describe themselves gradually. Retry on a later change, without searching nonstop.
            delay(500)
            return
        }
        if (bubble === microphone) microphone.avoid(textBox)
    }

    private fun listenForLayoutChanges(enabled: Boolean) {
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                if (enabled) LAYOUT_EVENTS else 0
        } ?: return
    }

    override fun onServiceConnected() {
        activeReference = WeakReference(this)
        // Cached positions go stale because the service listens for layout changes only while the mic is attached.
        setCacheEnabled(false)
        DictationShortcuts.sync(this)
    }

    override fun onCreateInputMethod() = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            val reason = if (restarting) "Dictation stopped because the editor restarted."
                else "Dictation stopped because a new text field opened."
            cancelSession(reason)
            refreshFloatingButton()
        }
        override fun onFinishInput() {
            cancelSession("Dictation stopped because the text field changed.")
            removeBubble()
        }
        override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int,
            newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
            if (oldSelStart != newSelStart || oldSelEnd != newSelEnd) {
                cancelSession("Dictation stopped because the cursor or selection moved.")
            }
        }
    }

    private fun cancelSession(reason: String? = null) {
        session.invalidate()
        target = null
        if (voice.state == VoiceController.State.IDLE || voice.state == VoiceController.State.CANCELLING) return
        voice.cancel()
        if (reason != null && !locked()) showError(reason)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType and LAYOUT_EVENTS != 0) {
            if (bubble?.keyboardVisible == true && voice.state == VoiceController.State.IDLE) layoutChanges.trySend(Unit)
            return
        }
        val packageName = event.packageName?.toString() ?: return
        if (event.eventTime < sessionStartTime || packageName == this.packageName) return
        // System UI announces overlays such as the volume panel while the editor still has focus.
        if (packageName == "com.android.systemui" && !event.isFullScreen && !locked()) return
        // IMEs announce their own window as the keyboard opens. The editor still belongs to the host app.
        val ime = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        if (ime?.substringBefore('/') == packageName) return
        lastPackage = packageName
        if ((target != null || voice.state != VoiceController.State.IDLE) && sessionPackage != packageName) {
            cancelSession("Dictation stopped because another app opened.")
        }
    }

    fun refreshFloatingButton() {
        val editor = inputMethod?.currentInputEditorInfo
        val eligible = active === this && preferences.floating && panel == null && !locked() &&
            editor != null && DictationField.acceptsBubble(editor.inputType) &&
            inputMethod?.currentInputConnection != null && models.selected() != null &&
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!eligible) {
            removeBubble()
            return
        }
        if (bubble != null) return
        val size = dp(FloatingMicrophone.SIZE_DP)
        val position = layout(size, size)
        val view = FloatingMicrophone(this, windows, position, ::startFromBubble, {
            if (voice.state == VoiceController.State.RECORDING) voice.stopRecording()
        }, cancel = { cancelSession() }, keyboardChanged = { visible ->
            if (visible) layoutChanges.trySend(Unit) else cancelSession("Dictation stopped because the keyboard closed.")
        })
        bubble = view
        windows.addView(view, position)
        listenForLayoutChanges(true)
    }

    private fun startFromBubble() {
        if (voice.state != VoiceController.State.IDLE || locked()) return
        val method = inputMethod ?: return
        val editor = method.currentInputEditorInfo ?: return
        if (!DictationField.acceptsBubble(editor.inputType)) return
        // Bind the tap to this editor before handing off to the visible foreground-service launcher.
        target = method.currentInputConnection ?: return
        sessionPackage = editor.packageName
        token = session.begin()
        sessionStartTime = android.os.SystemClock.uptimeMillis()
        startActivity(DictationShortcuts.launchIntent(this, "floating").putExtra("session", token))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "close") { closePanel(); return START_NOT_STICKY }
        if (intent == null) return START_NOT_STICKY
        val ready = intent.getParcelableExtra("ready", ResultReceiver::class.java)
        try {
            startForeground(DictationShortcuts.RECORDING_NOTIFICATION, DictationShortcuts.recordingNotification(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            foreground = true
            when {
                active !== this || locked() -> closePanel()
                voice.state != VoiceController.State.IDLE || panel != null -> Unit
                intent.action == "open" -> showPanel()
                intent.action == "dictate" && bubble?.keyboardVisible == true && preferences.floating &&
                    session.accepts(intent.getLongExtra("session", -1L)) && target != null -> startRecording()
                else -> stopRecordingService()
            }
        } catch (_: SecurityException) {
            Toast.makeText(this, "Allow microphone access in GriffBoard settings.", Toast.LENGTH_LONG).show()
            stopRecordingService()
        } catch (_: android.app.ForegroundServiceStartNotAllowedException) {
            Toast.makeText(this, "Voice could not start. Unlock your phone and try the shortcut again.", Toast.LENGTH_LONG).show()
            stopRecordingService()
        } finally { ready?.send(0, null) }
        return START_NOT_STICKY
    }

    private fun showPanel() {
        if (panel != null) return
        removeBubble()
        val context = ContextThemeWrapper(this, R.style.Theme_GriffBoard)
        val view = DictationPanel(context, ::primaryAction, ::closePanel, {
            resultText?.let {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Dictation", it))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
        }, {
            closePanel()
            startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        panel = view
        models.selected()?.let { view.ready(it.label) }
        windows.addView(view, layout(minOf(resources.displayMetrics.widthPixels - dp(32), dp(400)), -2).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(90)
        })
        main.postDelayed(idleClose, 120_000)
    }

    private fun primaryAction() {
        when (voice.state) {
            VoiceController.State.RECORDING -> { voice.stopRecording(); return }
            VoiceController.State.TRANSCRIBING -> { voice.cancel(); return }
            VoiceController.State.CANCELLING -> return
            VoiceController.State.IDLE -> Unit
        }
        if (resultText != null) { closePanel(); return }
        val editor = inputMethod?.currentInputEditorInfo
        if (editor != null && DictationField.isPassword(editor.inputType)) {
            panel?.error("Voice input is off in password fields."); return
        }
        token = session.begin()
        sessionStartTime = android.os.SystemClock.uptimeMillis()
        target = inputMethod?.currentInputConnection
        sessionPackage = editor?.packageName ?: lastPackage
        startRecording()
    }

    private fun startRecording() {
        val model = models.selected()
        if (model == null) {
            showError("Choose a downloaded voice model in Settings first.")
            if (panel == null) stopRecordingService()
            return
        }
        main.removeCallbacks(idleClose)
        voice.start(models.file(model).absolutePath, if (model.englishOnly) "en" else preferences.language)
    }

    private fun layout(width: Int, height: Int) = WindowManager.LayoutParams(width, height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT)

    private fun removeBubble() {
        bubble?.let {
            cancelSession()
            windows.removeView(it)
            bubble = null
            listenForLayoutChanges(false)
        }
    }
    private fun closePanel() {
        main.removeCallbacks(idleClose)
        session.invalidate()
        target = null
        resultText = null
        voice.cancel()
        panel?.let(windows::removeView)
        panel = null
        if (voice.state == VoiceController.State.IDLE) stopRecordingService()
        refreshFloatingButton()
    }
    private fun stopRecordingService() {
        if (foreground) stopForeground(STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }
    override fun onInterrupt() { closePanel() }
    override fun onUnbind(intent: Intent?): Boolean {
        activeReference.clear()
        closePanel()
        removeBubble()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        activeReference.clear()
        main.removeCallbacksAndMessages(null)
        closePanel()
        removeBubble()
        unregisterReceiver(screen)
        scope.cancel()
        super.onDestroy()
    }
    companion object {
        private const val LAYOUT_EVENTS = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_VIEW_SCROLLED
        private var activeReference = WeakReference<DictationAccessibilityService>(null)
        val active: DictationAccessibilityService? get() = activeReference.get()
    }
}
