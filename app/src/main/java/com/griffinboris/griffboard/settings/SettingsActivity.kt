package com.griffinboris.griffboard.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.griffinboris.griffboard.BuildConfig
import com.griffinboris.griffboard.dictation.DictationAccessibilityService
import com.griffinboris.griffboard.dictation.DictationPreferences
import com.griffinboris.griffboard.dictation.DictationShortcuts
import com.griffinboris.griffboard.models.ModelStore

@SuppressLint("SetTextI18n")
class SettingsActivity : AppCompatActivity() {
    private val ui by lazy { SettingsViews(this) }
    private val preferences by lazy { DictationPreferences(this) }
    private val models by lazy { ModelStore(this) }
    private lateinit var status: TextView
    private lateinit var hint: TextView
    private lateinit var setup: MaterialButton
    private lateinit var floating: MaterialSwitch
    private lateinit var modelButton: MaterialButton
    private lateinit var language: MaterialButton
    private val languages = linkedMapOf("auto" to "Detect language", "en" to "English", "es" to "Spanish",
        "fr" to "French", "de" to "German", "it" to "Italian", "pt" to "Portuguese", "ja" to "Japanese",
        "ko" to "Korean", "zh" to "Chinese")
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        refresh()
        if (!allowed) MaterialAlertDialogBuilder(this)
            .setTitle("Microphone access is off")
            .setMessage("Allow microphone access in Android app settings to record speech.")
            .setPositiveButton("App settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
            }
            .setNegativeButton("Not now", null).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = ui.page(this, "GriffBoard")
        content.addView(ui.label("Offline dictation with your usual keyboard."))
        val controls = ui.column()
        val setupCard = ui.card(controls).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(20)
            setCardBackgroundColor(com.google.android.material.color.MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer))
            strokeWidth = 0
        }
        status = ui.label("", 20f, true)
        hint = ui.label("", 15f)
        setup = ui.button("") {}
        floating = MaterialSwitch(this).apply {
            text = "Floating microphone"
            textSize = 17f
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            isChecked = preferences.floating
            setOnCheckedChangeListener { _, enabled ->
                preferences.floating = enabled
                DictationShortcuts.sync(this@SettingsActivity)
                refresh()
            }
        }
        controls.addView(status)
        controls.addView(hint)
        controls.addView(setup)
        controls.addView(floating)
        content.addView(setupCard)

        content.addView(ui.section("Try dictation"))
        content.addView(ui.label("Tap the mic to speak. Tap ✓ to insert text or × to cancel. Drag the mic up or down to move it.", 14f))
        content.addView(ui.card(EditText(this).apply {
            hint = "Tap here to open your keyboard"
            contentDescription = "Dictation test field"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 2
            maxLines = 4
            isSaveEnabled = false
        }))
        content.addView(ui.section("Preferences"))
        modelButton = ui.button("", true) { openModels() }
        content.addView(modelButton)
        language = ui.button("", true) {
            val codes = languages.keys.toList()
            MaterialAlertDialogBuilder(this).setTitle("Voice language")
                .setSingleChoiceItems(languages.values.toTypedArray(), codes.indexOf(preferences.language)) { dialog, index ->
                    preferences.language = codes[index]
                    dialog.dismiss()
                    refresh()
                }.setNegativeButton("Cancel", null).show()
        }
        content.addView(language)
        content.addView(ui.button("More shortcuts", true) {
            startActivity(Intent(this, DictationSettingsActivity::class.java))
        })
        content.addView(ui.section("Privacy"))
        content.addView(ui.label("Audio stays in memory until dictation ends. Only model downloads use the internet. No account, analytics, or recording history.", 14f))
        content.addView(ui.label("GriffBoard ${BuildConfig.VERSION_NAME} · Whisper on device", 13f))
        content.addView(ui.button("Open-source licenses", true) {
            MaterialAlertDialogBuilder(this).setTitle("Open-source licenses")
                .setMessage(assets.open("THIRD_PARTY_NOTICES.md").bufferedReader().use { it.readText() })
                .setPositiveButton("Close", null).show()
        })
    }

    private fun openModels() = startActivity(Intent(this, ModelsActivity::class.java))

    private fun accessibilitySetup() {
        MaterialAlertDialogBuilder(this).setTitle("Enable GriffBoard Voice")
            .setMessage("GriffBoard uses Accessibility to show the microphone and insert text. It receives field, cursor and app changes to cancel stale recordings. It also uses screen access to find the text box, so the microphone does not cover it. It uses only the position of the box, never the text on your screen.\n\nIn Accessibility, open Installed apps or Downloaded apps and enable GriffBoard Voice.")
            .setPositiveButton("Open Accessibility") { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Cancel", null).show()
    }

    override fun onResume() {
        super.onResume()
        DictationShortcuts.sync(this)
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::status.isInitialized) refresh()
    }

    private fun refresh() {
        val model = models.selected()
        modelButton.visibility = if (model == null) View.GONE else View.VISIBLE
        if (model != null) modelButton.text = "Voice models · ${model.label}"
        language.visibility = if (model?.englishOnly == false) View.VISIBLE else View.GONE
        language.text = "Voice language · ${languages.getValue(preferences.language)}"
        setup.visibility = View.VISIBLE
        floating.visibility = View.GONE
        when {
            model == null -> {
                status.text = "Choose a voice model"
                hint.text = "Start with Base English or choose a multilingual model. After the download, tap Use model."
                setup.text = "Choose voice model"
                setup.setOnClickListener { openModels() }
            }
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> {
                status.text = "Allow the microphone"
                hint.text = "Recording starts only when you tap the mic or Record."
                setup.text = "Allow microphone"
                setup.setOnClickListener { permission.launch(Manifest.permission.RECORD_AUDIO) }
            }
            DictationAccessibilityService.active == null -> {
                status.text = "Connect to text fields"
                hint.text = "Enable GriffBoard Voice in Accessibility so it can insert text into the field you select."
                setup.text = "Set up Accessibility"
                setup.setOnClickListener { accessibilitySetup() }
            }
            else -> {
                setup.visibility = View.GONE
                floating.visibility = View.VISIBLE
                status.text = if (preferences.floating) "Ready to dictate" else "Show the mic as you type"
                hint.text = "The mic appears above your keyboard in text fields. It stays hidden in passwords and number fields."
            }
        }
    }
}
