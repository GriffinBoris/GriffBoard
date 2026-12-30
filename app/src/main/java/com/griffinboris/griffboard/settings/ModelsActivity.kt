package com.griffinboris.griffboard.settings

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.griffinboris.griffboard.models.ModelCatalog

class ModelsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ui = SettingsViews(this)
        val content = ui.page(this, "Voice models")
        content.addView(ui.label("Download a model, then tap Use model. Larger models need more memory and may take longer on your phone.", 15f))
        val cards = mutableListOf<ModelCard>()
        for (englishOnly in listOf(true, false)) {
            content.addView(ui.section(if (englishOnly) "English" else "Multilingual"))
            for (model in ModelCatalog.models.filter { it.englishOnly == englishOnly }) {
                val card = ModelCard(this, model) {
                    cards.forEach { it.refresh() }
                }
                cards += card
                content.addView(card.view)
            }
        }
        content.addView(ui.button("Done") { finish() })
    }
}
