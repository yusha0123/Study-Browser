package com.studybrowser.secure.ui.history

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.studybrowser.secure.R
import com.studybrowser.secure.browser.BrowserHistory
import com.studybrowser.secure.ui.browser.BrowserActivity
import com.studybrowser.secure.ui.common.WindowInsetsHelper

/**
 * History, grouped by date with search and per-row delete — the layout
 * language of modern browsers (Chrome/Firefox): section headers, letter
 * avatars, host + time subtitles, swipe-free explicit delete.
 *
 * Tapping an entry re-opens it through the normal policy-checked navigation
 * (history can never smuggle an unapproved URL: entries are re-validated
 * on navigation).
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var history: BrowserHistory
    private lateinit var adapter: HistoryAdapter
    private lateinit var emptyView: View
    private lateinit var search: EditText
    private var query: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_history)

        WindowInsetsHelper.applyToolbarAndContentInsets(
            findViewById(R.id.historyToolbar),
            findViewById(R.id.historyContent),
        )

        history = BrowserHistory(this)
        emptyView = findViewById(R.id.historyEmpty)
        search = findViewById(R.id.historySearch)

        adapter = HistoryAdapter(
            onOpen = { url ->
                startActivity(
                    Intent(this, BrowserActivity::class.java).apply {
                        putExtra(EXTRA_URL, url)
                    },
                )
            },
            onDelete = { url ->
                history.delete(url)
                refresh()
            },
        )
        findViewById<RecyclerView>(R.id.historyList).apply {
            layoutManager = LinearLayoutManager(this@HistoryActivity)
            adapter = this@HistoryActivity.adapter
        }

        findViewById<View>(R.id.historyBack).setOnClickListener { finish() }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                refresh()
            }
        })

        findViewById<View>(R.id.historyClear).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.history_clear_title)
                .setMessage(R.string.history_clear_message)
                .setPositiveButton(R.string.history_clear_yes) { _, _ ->
                    history.clear()
                    refresh()
                    Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val entries: List<BrowserHistory.Entry> = history.entries()
        val filtered: List<BrowserHistory.Entry> = if (query.isEmpty()) {
            entries
        } else {
            val q: String = query.lowercase()
            entries.filter {
                it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
            }
        }
        val rows: List<HistoryGrouping.Row> = HistoryGrouping.group(filtered)
        adapter.submit(rows)
        emptyView.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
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
