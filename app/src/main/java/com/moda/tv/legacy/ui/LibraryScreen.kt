package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.moda.tv.R
import com.moda.tv.legacy.ui.components.LegacyImage
import com.moda.tv.legacy.ui.components.RoundedImageView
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
 * 历史 / 已看完 / 收藏（View 版）——按 master 黄金基准：4 列海报网格卡 + 进度条/看完角标 + 白框聚焦。
 * 遥控：网格内左右/下受控、首行上→清空按钮；点击卡片续播/进详情；清空先确认。
 */
class LibraryScreen(context: Context, vm: TvViewModel, private val kind: LibraryKind) : LegacyScreen(context, vm) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var didInitialFocus = false
    private val title = TextView(context).apply {
        setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); typeface = Typeface.DEFAULT_BOLD
    }
    private val clearBtn = TextView(context).apply {
        id = View.generateViewId()
        text = context.getString(R.string.lib_clear_all)
        setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setPadding(dp(18), dp(10), dp(18), dp(10))
        setBackgroundResource(R.drawable.legacy_icon_normal)
        isFocusable = true; isFocusableInTouchMode = true
        setOnClickListener { confirmClear() }
        setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_icon_focused else R.drawable.legacy_icon_normal)
            (v as TextView).setTextColor(if (has) LegacyColors.bg else LegacyColors.text)
        }
    }
    private val adapter = EntryAdapter()
    private val recycler = TrapRecyclerView(context).apply {
        layoutManager = GridLayoutManager(context, 4)
        adapter = this@LibraryScreen.adapter
        clipToPadding = false
        setPadding(dp(48), dp(8), dp(48), dp(24))
        addItemDecoration(Gap(dp(16)))
    }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        gravity = Gravity.CENTER; setPadding(dp(24), dp(40), dp(24), dp(24))
    }

    private val flow: StateFlow<List<LibraryEntry>> = when (kind) {
        LibraryKind.History -> vm.historyEntries
        LibraryKind.Completed -> vm.completedEntries
        LibraryKind.Favorites -> vm.favoriteEntries
    }

    init {
        setBackgroundColor(LegacyColors.bg)
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), dp(18), dp(48), dp(8))
        }
        bar.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(clearBtn)
        addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(status, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(recycler, LinearLayout.LayoutParams(MATCH, 0, 1f))
        recycler.upFromTopProvider = { clearBtn }
        scope.launch { flow.collect { refresh() } }
    }

    override fun refresh() {
        val list = flow.value
        title.text = when (kind) {
            LibraryKind.History -> context.getString(R.string.lib_hist_title, list.size)
            LibraryKind.Completed -> context.getString(R.string.lib_done_title, list.size)
            LibraryKind.Favorites -> context.getString(R.string.lib_fav_title, list.size)
        }
        clearBtn.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        adapter.submit(list)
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
            if (!didInitialFocus && recycler.childCount > 0 && adapter.itemCount > 0) {
                recycler.getChildAt(0)?.requestFocus(); didInitialFocus = true
            }
        }
    }

    private fun onOpen(e: LibraryEntry) {
        when (kind) {
            LibraryKind.History -> vm.resumeFromHistory(e)
            LibraryKind.Completed -> vm.resumeCompleted(e)
            LibraryKind.Favorites -> vm.push(Dest.Detail(e.cid, e.title))
        }
    }

    private fun confirmClear() {
        val msg = when (kind) {
            LibraryKind.History -> context.getString(R.string.lib_hist_clear_message, flow.value.size)
            LibraryKind.Completed -> context.getString(R.string.lib_done_clear_message, flow.value.size)
            LibraryKind.Favorites -> context.getString(R.string.lib_fav_clear_message, flow.value.size)
        }
        android.app.AlertDialog.Builder(context)
            .setMessage(msg)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_confirm) { _, _ ->
                when (kind) {
                    LibraryKind.History -> vm.clearHistory()
                    LibraryKind.Completed -> vm.clearCompleted()
                    LibraryKind.Favorites -> vm.clearFavorites()
                }
            }.show()
    }

    override fun onDetachedFromWindow() { scope.cancel(); super.onDetachedFromWindow() }

    private class ProgressOverlay(context: Context) : View(context) {
        var fraction = 0f
        private val track = Paint().apply { color = 0xCC000000.toInt() }
        private val fill = Paint().apply { color = LegacyColors.accent }
        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), track)
            c.drawRect(0f, 0f, width * fraction.coerceIn(0f, 1f), height.toFloat(), fill)
        }
    }

    private inner class EntryAdapter : RecyclerView.Adapter<EntryAdapter.VH>() {
        private var items: List<LibraryEntry> = emptyList()
        fun submit(data: List<LibraryEntry>) { if (data == items) return; items = data; notifyDataSetChanged() }

        inner class VH(val card: FrameLayout, val content: LinearLayout, val poster: ImageView, val title: TextView, val sub: TextView, val border: View) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = FrameLayout(context).apply { isFocusable = true; isFocusableInTouchMode = true }
            val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.legacy_card_normal) }
            val cover = FrameLayout(context)
            val poster = RoundedImageView(context).apply { cornerDp = 12f; aspectRatio = 4f / 3f; scaleType = ImageView.ScaleType.CENTER_CROP }
            cover.addView(poster, FrameLayout.LayoutParams(MATCH, WRAP))
            if (kind == LibraryKind.History) cover.addView(ProgressOverlay(context), FrameLayout.LayoutParams(MATCH, dp(6), Gravity.BOTTOM))
            if (kind == LibraryKind.Completed) {
                cover.addView(TextView(context).apply {
                    text = context.getString(R.string.lib_done_badge); setTextColor(0xFFFFFFFF.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setBackgroundResource(R.drawable.bg_badge_blue); setPadding(dp(8), dp(2), dp(8), dp(2))
                }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).apply { topMargin = dp(8); marginEnd = dp(8) })
            }
            content.addView(cover, LinearLayout.LayoutParams(MATCH, WRAP))
            val titleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(2)) }
            val title = TextView(context).apply {
                setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }
            titleRow.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
            val del = TextView(context).apply {
                text = context.getString(R.string.lib_delete); setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setPadding(dp(10), dp(4), dp(10), dp(4)); isFocusable = true; isFocusableInTouchMode = true; setBackgroundColor(0)
            }
            del.setOnFocusChangeListener { v, has ->
                v.setBackgroundResource(if (has) R.drawable.legacy_icon_focused else 0)
                (v as TextView).setTextColor(if (has) LegacyColors.bg else LegacyColors.textDim)
            }
            titleRow.addView(del, LinearLayout.LayoutParams(WRAP, WRAP))
            content.addView(titleRow, LinearLayout.LayoutParams(MATCH, WRAP))
            val sub = TextView(context).apply { setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPadding(dp(12), 0, dp(12), dp(10)) }
            content.addView(sub, LinearLayout.LayoutParams(MATCH, WRAP))
            card.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
            val border = View(context).apply { setBackgroundResource(R.drawable.legacy_card_border); visibility = View.GONE }
            card.addView(border, FrameLayout.LayoutParams(MATCH, MATCH))
            card.setOnFocusChangeListener { _, has -> border.visibility = if (has) View.VISIBLE else View.GONE }
            val vh = VH(card, content, poster, title, sub, border)
            card.setOnClickListener { val p = vh.adapterPosition; if (p != RecyclerView.NO_POSITION) onOpen(items[p]) }
            del.setOnClickListener { val p = vh.adapterPosition; if (p != RecyclerView.NO_POSITION) deleteEntry(items[p]) }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val e = items[position]
            holder.title.text = e.title
            LegacyImage.loadRaw(e.cover, holder.poster)
            if (kind == LibraryKind.History) {
                val cover = holder.content.getChildAt(0) as FrameLayout
                (cover.getChildAt(1) as? ProgressOverlay)?.fraction = if (e.durationMs > 0L) e.positionMs.toFloat() / e.durationMs else 0f
            }
            holder.sub.text = when (kind) {
                LibraryKind.History -> context.getString(R.string.lib_episode_no, e.episodeIndex + 1)
                LibraryKind.Completed -> context.getString(R.string.lib_done_badge)
                LibraryKind.Favorites -> ""
            }
            holder.sub.visibility = if (holder.sub.text.isBlank()) View.GONE else View.VISIBLE
        }

        override fun getItemCount(): Int = items.size
    }

    private fun deleteEntry(e: LibraryEntry) {
        when (kind) {
            LibraryKind.History -> vm.removeHistory(e.cid)
            LibraryKind.Completed -> vm.removeCompleted(e.cid, e.episodeIndex)
            LibraryKind.Favorites -> vm.removeFavorite(e.cid)
        }
    }

    private class Gap(private val gap: Int) : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val pos = parent.getChildAdapterPosition(view); if (pos == RecyclerView.NO_POSITION) return
            val col = pos % 4
            outRect.left = if (col == 0) 0 else gap / 2
            outRect.right = if (col == 3) 0 else gap / 2
            outRect.bottom = gap
        }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
