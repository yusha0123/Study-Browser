package com.studybrowser.secure.ui.history

import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.studybrowser.secure.R
import com.studybrowser.secure.browser.BrowserHistory
import com.studybrowser.secure.ui.browser.BrowserActivity

/**
 * Read-only list of approved pages visited in Study Browser.
 * Tapping an entry re-opens it through the normal policy-checked path
 * (history can never smuggle an unapproved URL: entries are re-validated
 * on navigation).
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var history: BrowserHistory
    private lateinit var adapter: ArrayAdapter<String>
    private var urls: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        history = BrowserHistory(this)
        val listView: ListView = findViewById(R.id.historyList)

        refresh()

        listView.setOnItemClickListener { _, _, position, _ ->
            val url: String = urls[position]
            val intent = Intent(this, BrowserActivity::class.java).apply {
                putExtra(EXTRA_URL, url)
            }
            startActivity(intent)
        }

        findViewById<Button>(R.id.historyClear).setOnClickListener {
            history.clear()
            refresh()
            Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    private fun refresh() {
        val entries: List<BrowserHistory.Entry> = history.entries()
        urls = entries.map { it.url }
        val labels: List<String> = entries.map { "${it.title}\n${it.url}" }
        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        findViewById<ListView>(R.id.historyList).adapter = adapter
        findViewById<ListView>(R.id.historyList).emptyView = null
        if (entries.isEmpty()) {
            adapter = ArrayAdapter(
                this,
                android.R.layout.simple_list_item_1,
                listOf(getString(R.string.history_empty)),
            )
            findViewById<ListView>(R.id.historyList).adapter = adapter
        }
    }

    companion object {
        const val EXTRA_URL: String = "com.studybrowser.secure.EXTRA_URL"

        /** Picks a history URL out of an intent, if present. */
        fun resultUrl(intent: Intent): String? =
            intent.getStringExtra(EXTRA_URL)

        /** Same as [resultUrl], but clears the extra so it is not re-opened. */
        fun consumeResultUrl(intent: Intent): String? {
            val url: String? = intent.getStringExtra(EXTRA_URL)
            if (url != null) intent.removeExtra(EXTRA_URL)
            return url
        }
    }
}
