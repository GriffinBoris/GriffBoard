package com.griffinboris.griffboard.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.griffinboris.griffboard.R
import com.griffinboris.griffboard.dictation.DictationPreferences
import com.griffinboris.griffboard.dictation.DictationShortcuts
import com.griffinboris.griffboard.dictation.DictationTileService

@SuppressLint("SetTextI18n")
class DictationSettingsActivity : AppCompatActivity() {
    private val preferences by lazy { DictationPreferences(this) }
    private val ui by lazy { SettingsViews(this) }
    private val switches = mutableListOf<Pair<MaterialSwitch, () -> Boolean>>()
    private var refreshing = false
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        preferences.notification = allowed
        DictationShortcuts.sync(this)
        refresh()
        if (!allowed) Toast.makeText(this, "Notification shortcut is off. Notifications can be allowed in app settings.", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = ui.page(this, "More shortcuts")
        content.addView(ui.label("These shortcuts open a panel with Record and Copy. Use it even when the floating microphone is hidden."))
        content.addView(ui.section("Open the panel"))
        val controls = ui.column()
        controls.addView(toggle("Quick Settings tile", { preferences.tile }) { preferences.tile = it })
        controls.addView(ui.button("Add Quick Settings tile", true) {
            if (!preferences.tile) {
                Toast.makeText(this, "Turn on Quick Settings tile first.", Toast.LENGTH_SHORT).show()
            } else {
                getSystemService(StatusBarManager::class.java).requestAddTileService(
                    ComponentName(this, DictationTileService::class.java), "GriffBoard Voice",
                    Icon.createWithResource(this, R.drawable.ic_microphone), mainExecutor) { result ->
                    val added = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                        result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                    Toast.makeText(this, if (added) "Tile is ready in Quick Settings." else "You can add the tile later from Quick Settings.", Toast.LENGTH_SHORT).show()
                }
            }
        })
        controls.addView(toggle("Notification shortcut", { preferences.notification }) { enabled ->
            if (enabled && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else preferences.notification = enabled
        })
        controls.addView(ui.label("Keep an Open dictation shortcut in the notification shade. The recording status notification is separate and required while the panel is open.", 13f))
        controls.addView(toggle("Side-button / app shortcut", { preferences.button }) { preferences.button = it })
        controls.addView(ui.label("Adds GriffBoard Voice to your apps so Samsung can assign it to a button. Turning this off disables that launcher shortcut.", 13f))
        controls.addView(ui.button("Set up a custom button", true) {
            MaterialAlertDialogBuilder(this).setTitle("Samsung side button")
                .setMessage("Turn on Side-button / app shortcut above.\n\nOpen Settings → Advanced features → Side button → Double press → Open app, then choose GriffBoard Voice.\n\nYour phone's available buttons and menus may differ. GriffBoard opens the recording panel; it does not intercept hardware buttons.")
                .setPositiveButton("Open device settings") { _, _ -> startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
                .setNegativeButton("Close", null).show()
        })
        content.addView(ui.card(controls))
        content.addView(ui.section("Using the panel"))
        content.addView(ui.label("Open a text field, launch a shortcut, then tap Record. Tap Stop to transcribe. A transcript is sent only to the original field; Copy is available for apps without a supported editor. Close the panel to discard its transcript. The panel closes after two minutes of inactivity.", 14f))
    }

    private fun toggle(label: String, value: () -> Boolean, changed: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        text = label
        minHeight = dp(56)
        layoutParams = LinearLayout.LayoutParams(-1, -2)
        isChecked = value()
        switches.add(this to value)
        setOnCheckedChangeListener { _, enabled ->
            if (!refreshing) {
                changed(enabled)
                DictationShortcuts.sync(this@DictationSettingsActivity)
                refresh()
            }
        }
    }

    override fun onResume() { super.onResume(); refresh() }
    private fun refresh() {
        refreshing = true
        switches.forEach { (view, value) -> view.isChecked = value() }
        refreshing = false
        DictationShortcuts.sync(this)
    }
}
