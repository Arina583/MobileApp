package com.example.forestRoute.activity

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.example.forestRoute.R
import io.noties.markwon.Markwon
import io.noties.markwon.ext.tables.TablePlugin

class HelpActivity : AppCompatActivity() {

    companion object {
        // Какой файл справки открыть: передаётся вызывающим экраном
        const val EXTRA_HELP_FILE = "help_file"
        const val EXTRA_HELP_TITLE = "help_title"
        private const val DEFAULT_HELP_FILE = "map.md"

        // Файл → заголовок тулбара (если вызывающий не передал свой)
        private val TITLES = mapOf(
            "map.md" to "Офлайн-карта: справка",
            "weather.md" to "Погода: справка",
            "hazard.md" to "Опасные участки: справка",
            "route.md" to "Построение маршрута: справка",
            "metrics.md" to "Метрики маршрута: справка",
            "history.md" to "История: справка"
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_help)

        val toolbar = findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        // Отодвигаем тулбар из-под статус-бара
        ViewCompat.setOnApplyWindowInsetsListener(toolbar) { view, insets ->
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            view.updatePadding(top = statusBar)
            insets
        }

        val fileName = intent.getStringExtra(EXTRA_HELP_FILE) ?: DEFAULT_HELP_FILE
        supportActionBar?.title =
            intent.getStringExtra(EXTRA_HELP_TITLE)
                ?: TITLES[fileName]
                        ?: "Справка"

        val markwon = Markwon.builder(this)
            .usePlugin(TablePlugin.create(this))
            .build()

        val tvHelp = findViewById<TextView>(R.id.tvHelp)
        markwon.setMarkdown(tvHelp, loadHelpText(fileName))
    }

    private fun loadHelpText(fileName: String): String = try {
        assets.open("help/$fileName")
            .bufferedReader()
            .use { it.readText() }
    } catch (e: Exception) {
        Log.e("HelpActivity", "Справка не найдена: $fileName", e)
        "# Справка временно недоступна\nПроверьте целостность установки приложения."
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
