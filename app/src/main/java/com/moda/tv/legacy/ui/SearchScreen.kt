package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.moda.tv.R
import com.moda.tv.data.ApiException
import com.moda.tv.data.Repo
import com.moda.tv.data.local.SearchHistoryStore
import com.moda.tv.data.local.SearchHistoryStoreImpl
import com.moda.tv.legacy.ui.components.LegacyImage
import com.moda.tv.model.VideoItem
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 搜索（View 版，按 master）：标题 + 输入框(系统输入法) + 未输入时热词/历史 + 4 列结果网格。
 * 遥控：首焦点输入框；确认=搜索；搜索后焦点落结果首卡；上下左右受控。
 */
class SearchScreen(context: Context, vm: TvViewModel) : LegacyScreen(context, vm) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val historyStore: SearchHistoryStore = SearchHistoryStoreImpl.create(context)

    private val input = EditText(context).apply {
        id = View.generateViewId()
        setTextColor(LegacyColors.text)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setHintTextColor(LegacyColors.textDim)
        setBackgroundResource(R.drawable.legacy_icon_normal)
        setPadding(dp(18), dp(10), dp(18), dp(10))
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_SEARCH
    }
    private val hotScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = false; overScrollMode = OVER_SCROLL_NEVER }
    private val hotRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val histTitleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(48), dp(10), dp(48), 0) }
    private val histScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = false; overScrollMode = OVER_SCROLL_NEVER }
    private val histRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); gravity = Gravity.CENTER
        setPadding(dp(24), dp(20), dp(24), dp(20))
    }
    private val adapter = ResultAdapter { vm.push(Dest.Detail(it.cid, it.title)) }
    private val recycler = TrapRecyclerView(context).apply {
        layoutManager = GridLayoutManager(context, 4)
        adapter = this@SearchScreen.adapter
        isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        setPadding(dp(48), dp(8), dp(48), dp(24))
        addItemDecoration(Gap(dp(16)))
    }
    private val content = FrameLayout(context)
    private lateinit var idleView: LinearLayout

    init {
        setBackgroundColor(LegacyColors.bg)

        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(48), dp(18), dp(48), dp(8)) }
        header.addView(TextView(context).apply {
            text = context.getString(R.string.search_title); setTextColor(LegacyColors.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f); typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, dp(20), 0)
        })
        header.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
        header.addView(primaryChip(context.getString(R.string.search_submit)) { submit() })
        header.addView(actionChip(context.getString(R.string.search_back)) { vm.pop() })
        addView(header, LinearLayout.LayoutParams(MATCH, WRAP))

        addView(status, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // 未输入态：热词 + 历史
        val idle = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val hotTitle = TextView(context).apply {
            text = context.getString(R.string.search_hotword_title); setTextColor(LegacyColors.textDim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setPadding(dp(48), dp(6), dp(48), dp(6))
        }
        idle.addView(hotTitle, LinearLayout.LayoutParams(MATCH, WRAP))
        hotScroll.addView(hotRow, ViewGroup.LayoutParams(WRAP, WRAP))
        idle.addView(hotScroll, LinearLayout.LayoutParams(MATCH, WRAP).apply { setPadding(dp(48), 0, dp(48), 0) })
        val clearHist = actionChip(context.getString(R.string.search_clear_history)) { scope.launch { historyStore.clear() } }
        histTitleRow.addView(TextView(context).apply {
            text = context.getString(R.string.search_history_title); setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        histTitleRow.addView(clearHist)
        idle.addView(histTitleRow, LinearLayout.LayoutParams(MATCH, WRAP))
        histScroll.addView(histRow, ViewGroup.LayoutParams(WRAP, WRAP))
        idle.addView(histScroll, LinearLayout.LayoutParams(MATCH, WRAP).apply { setPadding(dp(48), 0, dp(48), 0) })
        content.addView(idle, FrameLayout.LayoutParams(MATCH, MATCH))
        content.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))
        recycler.visibility = View.GONE
        this.idleView = idle
        recycler.upFromTopProvider = { input }

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { submit(); true } else false
        }
        input.setOnKeyListener { _, keyCode, event ->
            if (event.action == android.view.KeyEvent.ACTION_DOWN && (keyCode == android.view.KeyEvent.KEYCODE_ENTER || keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER)) { submit(); true } else false
        }

        loadHotWords()
        scope.launch { historyStore.entries.collect { renderHistory(it) } }
        status.text = context.getString(R.string.search_idle_hint)
        input.post { input.requestFocus(); showIme() }
    }

    private fun showIme() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun loadHotWords() {
        scope.launch {
            val words = runCatching { Repo.hotWords() }.getOrDefault(emptyList())
            hotRow.removeAllViews()
            for (w in words.take(16)) hotRow.addView(chip(w) { input.setText(w); submit() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(10) })
            if (words.isNotEmpty()) input.hint = context.getString(R.string.search_hint_hotword, words.first())
        }
    }

    private fun renderHistory(list: List<String>) {
        histRow.removeAllViews()
        for (w in list.take(16)) histRow.addView(chip(w) { input.setText(w); submit() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(10) })
        histScroll.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun showIdle() { adapter.submit(emptyList()); recycler.visibility = View.GONE; idleView.visibility = View.VISIBLE; status.text = context.getString(R.string.search_idle_hint) }

    private fun submit() {
        val q = input.text.toString().trim()
        val query = if (q.isEmpty()) input.hint?.toString()?.trim().orEmpty() else q
        if (query.isEmpty()) return
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(input.windowToken, 0)
        status.text = context.getString(R.string.search_loading, query)
        idleView.visibility = View.GONE
        recycler.visibility = View.VISIBLE
        scope.launch {
            try {
                val list = Repo.search(query)
                adapter.submit(list)
                status.text = if (list.isEmpty()) context.getString(R.string.search_no_result, query) else context.getString(R.string.search_result_count, list.size)
                scope.launch { historyStore.add(query) }
                recycler.post { if (list.isNotEmpty()) recycler.getChildAt(0)?.requestFocus() }
            } catch (e: ApiException) {
                status.text = appErrorText(context, e.error)
                recycler.visibility = View.GONE
            } catch (e: Exception) {
                status.text = context.getString(R.string.err_network)
                recycler.visibility = View.GONE
            }
        }
    }

    override fun refresh() = Unit

    override fun onDetachedFromWindow() { scope.cancel(); super.onDetachedFromWindow() }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        setBackgroundResource(R.drawable.legacy_icon_normal)
        isFocusable = true; isFocusableInTouchMode = true
        setOnClickListener { onClick() }
        setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_icon_focused else R.drawable.legacy_icon_normal)
            (v as TextView).setTextColor(if (has) LegacyColors.bg else LegacyColors.text)
        }
    }

    private fun primaryChip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label; setTextColor(0xFFFFFFFF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setPadding(dp(22), dp(10), dp(22), dp(10)); gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.legacy_cta)
        isFocusable = true; isFocusableInTouchMode = true
        setOnClickListener { onClick() }
        setOnFocusChangeListener { v, has -> v.setBackgroundResource(if (has) R.drawable.legacy_cta_focus else R.drawable.legacy_cta) }
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(10) }
    }

    private fun actionChip(label: String, onClick: () -> Unit): TextView = chip(label, onClick).apply {
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(10) }
    }

    private class Poster(context: Context) : androidx.appcompat.widget.AppCompatImageView(context) {
        init { scaleType = ImageView.ScaleType.FIT_XY }
        override fun onMeasure(w: Int, h: Int) { val width = MeasureSpec.getSize(w); setMeasuredDimension(width, width * 4 / 3) }
    }

    private inner class ResultAdapter(private val onClick: (VideoItem) -> Unit) : RecyclerView.Adapter<ResultAdapter.VH>() {
        private var items: List<VideoItem> = emptyList()
        fun submit(d: List<VideoItem>) { if (d == items) return; items = d; notifyDataSetChanged() }
        inner class VH(val card: FrameLayout, val poster: ImageView, val title: TextView, val border: View) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = FrameLayout(context).apply { isFocusable = true; isFocusableInTouchMode = true }
            val poster = Poster(context)
            card.addView(poster, FrameLayout.LayoutParams(MATCH, MATCH))
            val scrim = View(context).apply { setBackgroundResource(R.drawable.legacy_scrim_bottom) }
            card.addView(scrim, FrameLayout.LayoutParams(MATCH, dp(96), Gravity.BOTTOM))
            val title = TextView(context).apply {
                setTextColor(0xFFFFFFFF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); typeface = Typeface.DEFAULT_BOLD
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(12), 0, dp(12), dp(10))
            }
            card.addView(title, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
            val border = View(context).apply { setBackgroundResource(R.drawable.legacy_card_border); visibility = View.GONE }
            card.addView(border, FrameLayout.LayoutParams(MATCH, MATCH))
            card.setOnFocusChangeListener { _, has -> border.visibility = if (has) View.VISIBLE else View.GONE }
            val vh = VH(card, poster, title, border)
            card.setOnClickListener { val p = vh.adapterPosition; if (p != RecyclerView.NO_POSITION) onClick(items[p]) }
            return vh
        }
        override fun onBindViewHolder(holder: VH, position: Int) { val it2 = items[position]; holder.title.text = it2.title; LegacyImage.load(it2.thumbCover, holder.poster) }
        override fun getItemCount(): Int = items.size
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
