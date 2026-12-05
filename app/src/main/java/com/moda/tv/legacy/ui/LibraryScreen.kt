package com.moda.tv.legacy.ui

import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.moda.tv.R
import com.moda.tv.model.LibraryEntry
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class LibraryKind { History, Completed, Favorites }

/**
 * 历史 / 已看完 / 收藏 三页共用（View 版）。三者的差别只在数据源、点击行为、删除粒度——
 * 和 master 把 Dest 拆成三个路由的理由一样，但 UI 结构一致，所以复用同一屏、用 kind 分派。
 */
class LibraryScreen(context: Context, vm: TvViewModel, private val kind: LibraryKind) : LegacyScreen(context, vm) {

    private var didInitialFocus = false

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val title = TextView(context).apply {
        setTextColor(LegacyColors.text); textSize = 22f; setPadding(dp(12), dp(8), 0, dp(8))
    }
    private val clearBtn = chip(context.getString(R.string.lib_clear_all)) { confirmClear() }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim); textSize = 16f; gravity = Gravity.CENTER
        setPadding(dp(24), dp(24), dp(24), dp(24))
    }
    private val adapter = EntryAdapter()
    private val recycler = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        adapter = this@LibraryScreen.adapter
    }

    private val flow: StateFlow<List<LibraryEntry>> = when (kind) {
        LibraryKind.History -> vm.historyEntries
        LibraryKind.Completed -> vm.completedEntries
        LibraryKind.Favorites -> vm.favoriteEntries
    }

    init {
        setBackgroundColor(LegacyColors.bg)
        val back = chip(context.getString(R.string.search_back)) { vm.pop() }
        val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), dp(16), 0) }
        bar.addView(back)
        bar.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(clearBtn)
        addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(status, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(recycler, LinearLayout.LayoutParams(MATCH, 0, 1f))

        scope.launch { flow.collect { refresh() } }
    }

    override fun refresh() {
        val list = flow.value
        val titleRes = when (kind) {
            LibraryKind.History -> R.string.lib_hist_title
            LibraryKind.Completed -> R.string.lib_done_title
            LibraryKind.Favorites -> R.string.lib_fav_title
        }
        title.text = context.getString(titleRes, list.size)
        adapter.submit(list)
        clearBtn.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        if (list.isEmpty()) {
            status.visibility = View.VISIBLE
            status.text = when (kind) {
                LibraryKind.History -> context.getString(R.string.lib_hist_empty)
                LibraryKind.Completed -> context.getString(R.string.lib_done_empty)
                LibraryKind.Favorites -> context.getString(R.string.lib_fav_empty)
            }
            recycler.visibility = View.GONE
        } else {
            status.visibility = View.GONE
            recycler.visibility = View.VISIBLE
        }
        recycler.post {
            if (!didInitialFocus && findFocus() == null && recycler.childCount > 0 && list.isNotEmpty()) {
                recycler.getChildAt(0)?.requestFocus()
                if (findFocus() != null) didInitialFocus = true
            }
        }
    }

    private fun onOpen(entry: LibraryEntry) {
        when (kind) {
            LibraryKind.History -> vm.resumeFromHistory(entry)
            LibraryKind.Completed -> vm.resumeCompleted(entry)
            LibraryKind.Favorites -> vm.push(Dest.Detail(entry.cid, entry.title))
        }
    }

    private fun confirmClear() {
        val msg = when (kind) {
            LibraryKind.History -> context.getString(R.string.lib_hist_clear_message, flow.value.size)
            LibraryKind.Completed -> context.getString(R.string.lib_done_clear_message, flow.value.size)
            LibraryKind.Favorites -> context.getString(R.string.lib_fav_clear_message, flow.value.size)
        }
        AlertDialog.Builder(context)
            .setMessage(msg)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_confirm) { _, _ ->
                when (kind) {
                    LibraryKind.History -> vm.clearHistory()
                    LibraryKind.Completed -> vm.clearCompleted()
                    LibraryKind.Favorites -> vm.clearFavorites()
                }
            }
            .show()
    }

    override fun onDetachedFromWindow() {
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.text); textSize = 15f
        setPadding(dp(16), dp(10), dp(16), dp(10))
        isFocusable = true; isFocusableInTouchMode = true
        setBackgroundColor(LegacyColors.surface)
        setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
        setOnClickListener { onClick() }
    }

    private inner class EntryAdapter : RecyclerView.Adapter<EntryAdapter.VH>() {
        private var items: List<LibraryEntry> = emptyList()

        fun submit(data: List<LibraryEntry>) {
            if (data == items) return
            items = data
            notifyDataSetChanged()
        }

        inner class VH(val view: TextView) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(context).apply {
                setTextColor(LegacyColors.text); textSize = 16f
                setPadding(dp(20), dp(18), dp(20), dp(18))
                isFocusable = true; isFocusableInTouchMode = true
                setBackgroundColor(LegacyColors.surface)
            }
            tv.setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
            val vh = VH(tv)
            tv.setOnClickListener {
                val pos = vh.adapterPosition
                if (pos != RecyclerView.NO_POSITION) onOpen(items[pos])
            }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val e = items[position]
            holder.view.text = buildString {
                append(e.title)
                if (kind == LibraryKind.Completed && e.episodeIndex >= 0) append("  ").append(context.getString(R.string.lib_done_badge))
            }
        }

        override fun getItemCount(): Int = items.size
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
