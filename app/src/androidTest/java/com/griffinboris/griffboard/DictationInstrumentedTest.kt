package com.griffinboris.griffboard

import android.Manifest
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.allViews
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.griffinboris.griffboard.dictation.DictationAccessibilityService
import com.griffinboris.griffboard.dictation.DictationPreferences
import com.griffinboris.griffboard.dictation.DictationShortcuts
import com.griffinboris.griffboard.dictation.FloatingMicrophone
import com.griffinboris.griffboard.models.ModelStore
import com.griffinboris.griffboard.settings.SettingsActivity
import com.griffinboris.griffboard.settings.dp
import com.griffinboris.griffboard.voice.RecordingProgress
import com.griffinboris.griffboard.voice.VoiceController
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DictationInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).apply {
        serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
    }

    @Test fun shortcutsDefaultOffAndCanBeEnabledIndependently() {
        val preferences = DictationPreferences(context)
        val saved = listOf(preferences.floating, preferences.tile, preferences.notification, preferences.button)
        try {
            context.getSharedPreferences("dictation", 0).edit().clear().commit()
            assertFalse(preferences.floating || preferences.tile || preferences.notification || preferences.button)
            assertFalse(preferences.allows(null))
            assertFalse(preferences.allows("unknown"))
            preferences.button = true
            DictationShortcuts.sync(context)
            assertTrue(preferences.allows("button"))
            assertFalse(preferences.allows("tile"))
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, componentState("VoiceShortcut"))
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, componentState("DictationTileService"))
            preferences.tile = true
            preferences.button = false
            DictationShortcuts.sync(context)
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, componentState("VoiceShortcut"))
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, componentState("DictationTileService"))
            assertFalse(preferences.floating || preferences.notification)
            shell("pm grant ${context.packageName} ${Manifest.permission.POST_NOTIFICATIONS}")
            preferences.notification = true
            DictationShortcuts.sync(context)
            await { context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == 202 } }
            preferences.notification = false
            DictationShortcuts.sync(context)
            await { context.getSystemService(NotificationManager::class.java).activeNotifications.none { it.id == 202 } }
        } finally {
            preferences.floating = saved[0]; preferences.tile = saved[1]
            preferences.notification = saved[2]; preferences.button = saved[3]
            instrumentation.runOnMainSync { DictationShortcuts.sync(context) }
        }
    }

    @Test fun accessibilityInsertsWithoutChangingKeyboardAndRejectsOldEditorConnection() = withService {
        val originalKeyboard = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var first: EditText
            lateinit var second: EditText
            scenario.onActivity { activity ->
                first = EditText(activity).apply { id = 1001; setText("Hello "); setSelection(length()) }
                second = EditText(activity).apply { id = 1002 }
                activity.setContentView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(first); addView(second)
                })
                first.requestFocus()
                activity.getSystemService(InputMethodManager::class.java).showSoftInput(first, 0)
            }
            await { DictationAccessibilityService.active?.inputMethod?.currentInputConnection != null }
            val connection = DictationAccessibilityService.active!!.inputMethod!!.currentInputConnection!!
            scenario.onActivity { first.onCreateInputConnection(EditorInfo())!!.setComposingText("world", 1) }
            instrumentation.runOnMainSync { connection.commitText("!", 1, null) }
            await { first.text.toString() == "Hello world!" }
            scenario.onActivity { second.requestFocus() }
            await { DictationAccessibilityService.active!!.inputMethod!!.currentInputEditorInfo?.fieldId == 1002 }
            instrumentation.runOnMainSync { connection.commitText("stale", 1, null) }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertEquals("Hello world!", first.text.toString())
                assertEquals("", second.text.toString())
            }
            assertEquals(originalKeyboard, Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))
        }
    }

    @Test fun panelRecordingCancelsOnFieldChangeAndCanRestartThenClose() = withService {
        assumeNotNull(ModelStore(context).selected())
        shell("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}")
        val preferences = DictationPreferences(context)
        val original = preferences.button
        preferences.button = true
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                lateinit var first: EditText
                lateinit var second: EditText
                scenario.onActivity { activity ->
                    first = EditText(activity)
                    second = EditText(activity)
                    activity.setContentView(LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(first); addView(second)
                    })
                    first.requestFocus()
                    activity.getSystemService(InputMethodManager::class.java).showSoftInput(first, 0)
                }
                await { DictationAccessibilityService.active?.inputMethod?.currentInputConnection != null }
                scenario.onActivity { it.startActivity(DictationShortcuts.launchIntent(it, "button")) }
                await { node("Record") != null }
                await { first.hasWindowFocus() }
                saveScreenshot("dictation-ready.png")
                click("Record")
                await { node("Stop") != null }
                saveScreenshot("dictation-recording.png")
                scenario.onActivity { second.requestFocus() }
                await { node("Record") != null }
                assertNotNull(node("Dictation stopped because the text field changed."))
                click("Record")
                await { node("Stop") != null }
                click("Close")
                await { context.getSystemService(NotificationManager::class.java).activeNotifications.none { it.id == 201 } }
                scenario.onActivity {
                    assertEquals("", first.text.toString())
                    assertEquals("", second.text.toString())
                }
            }
        } finally { preferences.button = original }
    }

    @Test fun doneTranscribesFixtureIntoOriginalFieldAndReturnsToMic() = withService {
        org.junit.Assume.assumeTrue(ModelStore(context).selected()?.id == "tiny.en-q5_1")
        shell("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}")
        val preferences = DictationPreferences(context)
        val original = preferences.floating
        val service = DictationAccessibilityService.active!!
        val recorder = service.recorderFactory
        try {
            preferences.floating = true
            instrumentation.runOnMainSync { service.recorderFactory = ::SpeechFixture }
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                lateinit var field: EditText
                scenario.onActivity { activity ->
                    field = EditText(activity)
                    activity.setContentView(field)
                    field.requestFocus()
                    activity.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0)
                }
                val mic = "Start dictation. Drag up or down to move."
                await { node(mic) != null }
                click(mic)
                await { node("Done. Insert dictation") != null }
                announceWindow("com.android.systemui", fullScreen = false)
                assertNotNull(node("Done. Insert dictation"))
                click("Done. Insert dictation")
                await { node("Transcribing dictation") != null }
                await(60_000) { node(mic) != null }
                scenario.onActivity {
                    val text = field.text.toString().lowercase()
                    assertTrue("Expected the speech fixture in the editor", text.contains("ask not") && text.contains("country"))
                }
                await { context.getSystemService(NotificationManager::class.java).activeNotifications.none { it.id == 201 } }
            }
        } finally {
            preferences.floating = original
            instrumentation.runOnMainSync {
                service.recorderFactory = recorder
                DictationShortcuts.sync(context)
            }
        }
    }

    @Test fun floatingCapsuleStretchesFromTheMicAndReturnsToIt() = withService {
        val service = DictationAccessibilityService.active!!
        val windows = service.getSystemService(WindowManager::class.java)
        val preferences = DictationPreferences(context)
        val original = preferences.floating
        val mic = "Start dictation. Drag up or down to move."
        try {
            preferences.floating = false
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                lateinit var bubble: FloatingMicrophone
                scenario.onActivity { activity ->
                    val size = service.dp(FloatingMicrophone.SIZE_DP)
                    val params = WindowManager.LayoutParams(size, size,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
                    bubble = FloatingMicrophone(service, windows, params, start = {
                        bubble.state(VoiceController.State.RECORDING)
                        bubble.progress(RecordingProgress(8, floatArrayOf(0.8f, 0.9f, 0.6f)))
                    }, finish = { bubble.state(VoiceController.State.TRANSCRIBING) },
                        cancel = { bubble.state(VoiceController.State.IDLE) }, keyboardChanged = {})
                    val field = EditText(activity)
                    activity.setContentView(field)
                    field.requestFocus()
                    activity.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0)
                    windows.addView(bubble, params)
                }
                try {
                    // The window must shrink back to the capsule, or its empty part would block touches.
                    fun settledAt(width: Int) = await { bubble.width == service.dp(width) }
                    // On a busy device, the view and accessibility can both miss the last window move. The window manager knows.
                    fun bounds(control: String): Rect {
                        val frame = Regex("""ty=ACCESSIBILITY_OVERLAY[\s\S]*?\bframe=\[(\d+),(\d+)]""").find(shell("dumpsys window windows"))!!
                        val (windowLeft, windowTop) = frame.groupValues.drop(1).map(String::toInt)
                        val view = bubble.allViews.first { it.contentDescription == control }
                        val (left, top) = IntArray(2).also(view::getLocationInWindow)
                        return Rect(0, 0, view.width, view.height).apply { offset(windowLeft + left, windowTop + top) }
                    }
                    await { node(mic) != null }
                    settledAt(56)
                    val rightEdge = windows.currentWindowMetrics.bounds.width() - service.dp(16)
                    // Height can still follow a rising keyboard.
                    fun staysOnTheRight(control: String) {
                        val expected = rightEdge - service.dp(56) to rightEdge
                        val until = SystemClock.uptimeMillis() + 5_000
                        fun edges() = bounds(control).let { it.left to it.right }
                        while (edges() != expected && SystemClock.uptimeMillis() < until) SystemClock.sleep(50)
                        assertEquals("$control must stay on the right", expected, edges())
                    }
                    staysOnTheRight(mic)
                    SystemClock.sleep(500)
                    saveScreenshot("capsule-mic.png")
                    click(mic)
                    await { node("0:08") != null }
                    settledAt(280)
                    staysOnTheRight("Done. Insert dictation")
                    SystemClock.sleep(500)
                    saveScreenshot("capsule-recording.png")
                    click("Done. Insert dictation")
                    await { node("Transcribing dictation") != null }
                    settledAt(204)
                    assertNull(node("Done. Insert dictation"))
                    instrumentation.runOnMainSync {
                        assertFalse(bubble.allViews.any { it.isShown && it is TextView })
                    }
                    saveScreenshot("capsule-transcribing.png")
                    instrumentation.runOnMainSync {
                        bubble.inserted()
                        bubble.state(VoiceController.State.IDLE)
                    }
                    settledAt(56)
                    staysOnTheRight(mic)
                    saveScreenshot("capsule-inserted.png")
                    assertNull(node("Transcribing dictation"))
                    click(mic)
                    settledAt(280)
                    click("Cancel dictation")
                    await { node(mic) != null }
                    settledAt(56)
                    staysOnTheRight(mic)
                    automation.waitForIdle(300, 5000)
                    val microphone = bounds(mic)
                    val x = microphone.centerX()
                    val y = microphone.centerY()
                    shell("input touchscreen swipe $x $y ${x - service.dp(64)} ${y - service.dp(40)} 600")
                    await { bounds(mic).top < microphone.top }
                    staysOnTheRight(mic)
                    scenario.onActivity { it.window.insetsController!!.hide(WindowInsets.Type.ime()) }
                    await { !bubble.keyboardVisible }
                    scenario.onActivity { it.window.insetsController!!.show(WindowInsets.Type.ime()) }
                    // The next keyboard gets a fresh position instead of the dragged one.
                    await { bubble.keyboardVisible && bounds(mic) == microphone }
                } finally {
                    instrumentation.runOnMainSync { windows.removeView(bubble) }
                }
            }
        } finally {
            preferences.floating = original
            instrumentation.runOnMainSync { DictationShortcuts.sync(context) }
        }
    }

    @Test fun fieldMicFollowsKeyboardStartsInOneTapAndCancelsOnChange() = withService {
        assumeNotNull(ModelStore(context).selected())
        shell("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}")
        val preferences = DictationPreferences(context)
        val original = preferences.floating
        val microphone = "Start dictation. Drag up or down to move."
        val done = "Done. Insert dictation"
        try {
            preferences.floating = true
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                lateinit var first: EditText
                lateinit var second: EditText
                lateinit var password: EditText
                scenario.onActivity { activity ->
                    first = EditText(activity).apply { id = 1101 }
                    second = EditText(activity).apply { id = 1102 }
                    password = EditText(activity).apply {
                        id = 1103
                        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    }
                    activity.setContentView(LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(first)
                        addView(second)
                        addView(password)
                    })
                    first.requestFocus()
                    activity.getSystemService(InputMethodManager::class.java).showSoftInput(first, 0)
                }
                fun clearsToolbar(control: String): Boolean {
                    val bounds = Rect()
                    node(control)?.getBoundsInScreen(bounds) ?: return false
                    var toolbarTop = 0
                    scenario.onActivity {
                        val metrics = it.windowManager.currentWindowMetrics
                        val ime = metrics.windowInsets.getInsets(WindowInsets.Type.ime())
                        if (ime.bottom > 0) toolbarTop = metrics.bounds.bottom - ime.bottom - it.dp(48)
                    }
                    return !bounds.isEmpty && bounds.bottom < toolbarTop
                }
                await { clearsToolbar(microphone) }
                saveScreenshot("field-mic.png")
                click(microphone)
                await { node(done) != null }
                announceWindow("com.android.systemui", fullScreen = false)
                await { node("0:01") != null }
                assertTrue("Recording bar overlaps toolbar", clearsToolbar(done))
                saveScreenshot("field-recording.png")
                click("Cancel dictation")
                await { node(microphone) != null }
                click(microphone)
                await { node(done) != null }
                announceWindow("com.android.systemui", fullScreen = true)
                await { node(microphone) != null }
                click(microphone)
                await { node(done) != null }
                announceWindow("com.android.settings", fullScreen = false)
                await { node(microphone) != null }
                click(microphone)
                await { node(done) != null }
                scenario.onActivity { second.requestFocus() }
                await { clearsToolbar(microphone) && node(done) == null }
                await { context.getSystemService(NotificationManager::class.java).activeNotifications.none { it.id == 201 } }
                scenario.onActivity { password.requestFocus() }
                await { node(microphone) == null }
                scenario.onActivity { first.requestFocus() }
                await { node(microphone) != null }
                scenario.onActivity { it.window.insetsController!!.hide(android.view.WindowInsets.Type.ime()) }
                await { node(microphone) == null }
                scenario.onActivity {
                    assertTrue(first.text.isEmpty())
                    assertTrue(second.text.isEmpty())
                }
            }
        } finally {
            preferences.floating = original
            instrumentation.runOnMainSync { DictationShortcuts.sync(context) }
        }
    }

    @Test fun fieldMicStaysClearOfAGrowingTextBox() = withService {
        assumeNotNull(ModelStore(context).selected())
        shell("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}")
        val preferences = DictationPreferences(context)
        val original = preferences.floating
        val microphone = "Start dictation. Drag up or down to move."
        try {
            preferences.floating = true
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                lateinit var message: EditText
                scenario.onActivity { activity ->
                    message = EditText(activity)
                    val composer = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = android.view.Gravity.BOTTOM
                        fitsSystemWindows = true
                        addView(message, LinearLayout.LayoutParams(-1, -2))
                        // The row of buttons that chat apps put between the message and the keyboard.
                        addView(TextView(activity), LinearLayout.LayoutParams(-1, activity.dp(56)))
                    }
                    activity.setContentView(composer)
                    message.requestFocus()
                    activity.getSystemService(InputMethodManager::class.java).showSoftInput(message, 0)
                }
                fun spaceAboveBox(): Int? {
                    val mic = Rect().also { (node(microphone) ?: return null).getBoundsInScreen(it) }
                    val box = IntArray(2)
                    scenario.onActivity { message.getLocationOnScreen(box) }
                    return box[1] - mic.bottom
                }
                fun sitsJustAbove() = spaceAboveBox()?.let { it in context.dp(8)..context.dp(24) } == true
                await { sitsJustAbove() }
                saveScreenshot("field-composer.png")
                scenario.onActivity { message.setText("One\nTwo\nThree\nFour") }
                await { sitsJustAbove() }
                saveScreenshot("field-composer-grown.png")
                scenario.onActivity { message.setText("Line\n".repeat(40)) }
                await { spaceAboveBox()?.let { it < 0 } == true }
            }
        } finally {
            preferences.floating = original
            instrumentation.runOnMainSync { DictationShortcuts.sync(context) }
        }
    }

    @Test fun manualShortcutsOpenTheSamePanel() = withService {
        shell("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}")
        shell("pm grant ${context.packageName} ${Manifest.permission.POST_NOTIFICATIONS}")
        val preferences = DictationPreferences(context)
        val saved = listOf(preferences.floating, preferences.notification, preferences.button, preferences.tile)
        val previousTiles = shell("settings get secure sysui_qs_tiles").trim()
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                preferences.notification = true
                preferences.button = true
                preferences.tile = true
                instrumentation.runOnMainSync { DictationShortcuts.sync(context) }
                shell("cmd statusbar expand-notifications")
                val notification = "Tap to open dictation without changing keyboards"
                await { node(notification) != null }
                click(notification)
                await { node("Record") != null }
                click("Close")
                await { node("Record") == null }
                val tile = "${context.packageName}/.dictation.DictationTileService"
                shell("cmd statusbar add-tile $tile")
                shell("cmd statusbar expand-settings")
                await { node("GriffBoard Voice") != null }
                shell("cmd statusbar click-tile $tile")
                await { node("Record") != null }
                click("Close")
                scenario.onActivity {
                    it.startActivity(Intent(Intent.ACTION_MAIN).setComponent(ComponentName(context.packageName,
                        "${context.packageName}.dictation.VoiceShortcut")))
                }
                await { node("Record") != null }
                click("Close")
            }
        } finally {
            shell("cmd statusbar collapse")
            preferences.floating = saved[0]; preferences.notification = saved[1]; preferences.button = saved[2]
            preferences.tile = saved[3]
            instrumentation.runOnMainSync { DictationShortcuts.sync(context) }
            if (previousTiles != "null") shell("settings put secure sysui_qs_tiles '$previousTiles'")
        }
    }

    private fun announceWindow(owner: String, fullScreen: Boolean) {
        instrumentation.runOnMainSync {
            val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
                packageName = owner
                eventTime = SystemClock.uptimeMillis()
                isFullScreen = fullScreen
            }
            DictationAccessibilityService.active!!.onAccessibilityEvent(event)
        }
    }

    private fun withService(action: () -> Unit) {
        val setting = "enabled_accessibility_services"
        val previous = shell("settings get secure $setting").trim()
        val service = "${context.packageName}/.dictation.DictationAccessibilityService"
        val enabled = if (previous == "null" || previous.isEmpty()) service else "$previous:$service"
        shell("settings put secure $setting $enabled")
        try {
            await { DictationAccessibilityService.active != null }
            action()
        } finally {
            instrumentation.runOnMainSync { DictationAccessibilityService.active?.onInterrupt() }
            if (previous == "null") shell("settings delete secure $setting")
            else shell("settings put secure $setting '$previous'")
        }
    }

    private fun componentState(name: String) = context.packageManager.getComponentEnabledSetting(
        ComponentName(context.packageName, "${context.packageName}.dictation.$name"))
    private fun shell(command: String): String = automation.executeShellCommand(command).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText()
    }
    private fun node(text: String): AccessibilityNodeInfo? {
        fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.text?.toString() == text || node.contentDescription?.toString() == text) return node
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                find(child)?.let { return it }
            }
            return null
        }
        return automation.windows.firstNotNullOfOrNull { it.root?.let(::find) }
    }
    private fun click(text: String) {
        var target = node(text)!!
        while (!target.isClickable && target.parent != null) target = target.parent
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }
    private fun saveScreenshot(name: String) {
        val bitmap = automation.takeScreenshot()
        File(context.cacheDir, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    private fun await(timeout: Long = 10_000, condition: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + timeout
        while (!condition() && SystemClock.uptimeMillis() < until) SystemClock.sleep(50)
        assertTrue("Condition did not become true before timeout", condition())
    }
}
