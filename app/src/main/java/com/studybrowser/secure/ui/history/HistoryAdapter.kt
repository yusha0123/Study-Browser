package com.studybrowser.secure.ui.history

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.studybrowser.secure.R

/**
 * History list with date-section headers and rich rows (avatar, title,
 * host line, per-row delete). Small lists (< 100 rows), so a full refresh
 * on every change is fine — no diffing machinery.
 */
class HistoryAdapter(
    private val onOpen: (String) -> Unit,
    private val onDelete: (String) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var rows: List<HistoryGrouping.Row> = emptyList()
        private set

    fun submit(rows: List<HistoryGrouping.Row>) {
        this.rows = rows
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is HistoryGrouping.Row.Header -> TYPE_HEADER
        is HistoryGrouping.Row.Item -> TYPE_ITEM
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater: LayoutInflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(inflater.inflate(R.layout.item_history_header, parent, false))
        } else {
            ItemHolder(inflater.inflate(R.layout.item_history, parent, false), onOpen, onDelete)
        }
    }

    override fun getItemCount(): Int = rows.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row: HistoryGrouping.Row = rows[position]) {
            is HistoryGrouping.Row.Header -> (holder as HeaderHolder).bind(row.title)
            is HistoryGrouping.Row.Item -> (holder as ItemHolder).bind(row)
        }
    }

    private class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.headerTitle)
        fun bind(text: String) {
            title.text = text
        }
    }

    private class ItemHolder(
        view: View,
        private val onOpen: (String) -> Unit,
        private val onDelete: (String) -> Unit,
    ) : RecyclerView.ViewHolder(view) {
        private val avatar: TextView = view.findViewById(R.id.itemAvatar)
        private val title: TextView = view.findViewById(R.id.itemTitle)
        private val subtitle: TextView = view.findViewById(R.id.itemSubtitle)
        private val delete: ImageButton = view.findViewById(R.id.itemDelete)

        fun bind(row: HistoryGrouping.Row.Item) {
            val entry = row.entry
            val host: String = HistoryGrouping.hostOf(entry.url)
            avatar.text = HistoryGrouping.avatarLetter(host)
            avatar.backgroundTintList = ColorStateList.valueOf(HistoryGrouping.avatarColor(host))
            title.text = entry.title.ifEmpty { entry.url }
            subtitle.text = HistoryGrouping.subtitle(entry)
            itemView.setOnClickListener { onOpen(entry.url) }
            delete.setOnClickListener { onDelete(entry.url) }
        }
    }

    companion object {
        private const val TYPE_HEADER: Int = 0
        private const val TYPE_ITEM: Int = 1
    }
}
