package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.moda.tv.R
import com.moda.tv.legacy.ui.components.LegacyImage
import com.moda.tv.model.HomeTab
import com.moda.tv.model.VideoItem
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 首页（View 版）——按 master（Compose）黄金基准 1:1 重做。
 * 版式/配色/图标/角标/六键焦点全部对齐原版。
 */
class HomeScreen(context: Context, vm: TvViewModel) : LegacyScreen(context, vm) {

    private var didInitialFocus = false
    private val tabChips = LinkedHashMap<HomeTab, TextView>()
    private val iconViews = ArrayList<ImageView>()
    private val adapter = CardAdapter { item -> vm.push(Dest.Detail(item.cid, item.title)) }
    private val recycler = TrapRecyclerView(context).apply {
        layoutManager = GridLayoutManager(context, GRID_COLUMNS)
        adapter = this@HomeScreen.adapter
        clipToPadding = false
        setPadding(dp(48), dp(8), dp(48), dp(24))
        addItemDecoration(HGap(dp(16)))
    }
    private val timeText = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setPadding(dp(20), 0, 0, 0)
    }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(24), dp(24), dp(24))
    }
    private val statusFrame = FrameLayout(context)
    private lateinit var tabsRow: TrapRow

    init {
        orientation = VERTICAL
        setBackgroundColor(LegacyColors.bg)
        addView(buildToolbar(), LinearLayout.LayoutParams(MATCH, WRAP))
        addView(buildTabRail(), LinearLayout.LayoutParams(MATCH, WRAP))
        statusFrame.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))
        statusFrame.addView(status, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(statusFrame, LinearLayout.LayoutParams(MATCH, 0, 1f))
        status.setOnClickListener { if (vm.homeError != null) vm.refreshAllHome("错误重试") }
        wireFocus()
    }

    private fun selectedTabView(): TextView? =
        tabChips[vm.homeTab] ?: tabChips[HomeTab.entries.first()]

    private fun wireFocus() {
        val firstIcon = iconViews.firstOrNull()
        tabsRow.upProvider = { firstIcon }
        tabsRow.downProvider = { recycler.getChildAt(0) }
        recycler.upFromTopProvider = { selectedTabView() }
        for (iv in iconViews) iv.nextFocusDownId = selectedTabView()?.id ?: View.NO_ID
    }

    private fun buildToolbar(): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), dp(16), dp(48), dp(6))
        }
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_brand_modatv)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        row.addView(TextView(context).apply {
            text = "ModaTv"
            setTextColor(LegacyColors.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), 0, 0, 0)
        })
        row.addView(timeText)
        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(iconButton(R.drawable.ic_m_refresh) { vm.refreshHome() })
        row.addView(iconButton(R.drawable.ic_m_search) { vm.push(Dest.Search) })
        row.addView(iconButton(R.drawable.ic_m_history) { vm.push(Dest.History) })
        row.addView(iconButton(R.drawable.ic_m_favorite) { vm.push(Dest.Favorites) })
        row.addView(iconButton(R.drawable.ic_m_check) { vm.push(Dest.Completed) })
        row.addView(iconButton(R.drawable.ic_m_settings) { vm.push(Dest.Settings) })
        return row
    }

    private fun iconButton(iconRes: Int, onClick: () -> Unit): ImageView {
        val size = dp(46)
        val iv = ImageView(context).apply {
            id = View.generateViewId()
            setImageResource(iconRes)
            setColorFilter(LegacyColors.text)
            setBackgroundResource(R.drawable.legacy_icon_normal)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            scaleType = ImageView.ScaleType.FIT_CENTER
            isFocusable = true
            isFocusableInTouchMode = true
        }
        iv.layoutParams = LinearLayout.LayoutParams(size, size).apply { marginStart = dp(14) }
        iv.setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_icon_focused else R.drawable.legacy_icon_normal)
            (v as ImageView).setColorFilter(if (has) LegacyColors.bg else LegacyColors.text)
        }
        iv.setOnClickListener { onClick() }
        iconViews.add(iv)
        return iv
    }

    private fun buildTabRail(): View {
        tabsRow = TrapRow(context).apply { setPadding(dp(48), dp(8), dp(48), dp(8)); gravity = Gravity.CENTER_VERTICAL }
        for (tab in HomeTab.entries) {
            val chip = TextView(context).apply {
                id = View.generateViewId()
                text = context.getString(tab.titleRes)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                setTextColor(LegacyColors.textDim)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                isFocusable = true
                isFocusableInTouchMode = true
            }
            chip.setOnClickListener { vm.selectHomeTab(tab) }
            chip.setOnFocusChangeListener { v, has ->
                paintTab(tab, v as TextView, has)
                if (has) vm.selectHomeTab(tab)
            }
            tabChips[tab] = chip
            tabsRow.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(10) })
        }
        return HorizontalScrollView(context).apply {
            isFillViewport = false
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(tabsRow, ViewGroup.LayoutParams(WRAP, WRAP))
        }
    }

    private fun paintTab(tab: HomeTab, tv: TextView, focused: Boolean) {
        when {
            focused -> {
                tv.setBackgroundResource(R.drawable.legacy_tab_focused)
                tv.setTextColor(LegacyColors.bg); tv.typeface = Typeface.DEFAULT_BOLD
            }
            tab == vm.homeTab -> {
                tv.setBackgroundResource(R.drawable.legacy_tab_selected)
                tv.setTextColor(LegacyColors.text); tv.typeface = Typeface.DEFAULT_BOLD
            }
            else -> {
                tv.setBackgroundColor(0)
                tv.setTextColor(LegacyColors.textDim); tv.typeface = Typeface.DEFAULT
            }
        }
    }

    override fun refresh() {
        for ((tab, chip) in tabChips) paintTab(tab, chip, chip.hasFocus())
        for (iv in iconViews) iv.nextFocusDownId = selectedTabView()?.id ?: View.NO_ID
        timeText.text = timeLabel()
        val items = vm.homeFeeds[vm.homeTab]?.items.orEmpty()
        adapter.submit(items)
        when {
            items.isNotEmpty() -> { status.visibility = View.GONE; recycler.visibility = View.VISIBLE }
            vm.homeLoading -> showStatus(context.getString(R.string.home_loading_tab, context.getString(vm.homeTab.titleRes)))
            vm.homeError != null -> showStatus(appErrorText(context, vm.homeError!!) + "\n" + context.getString(R.string.core_retry))
            else -> showStatus(context.getString(R.string.home_empty_tab, context.getString(vm.homeTab.titleRes)))
        }
        recycler.post {
            if (!didInitialFocus && recycler.childCount > 0 && adapter.itemCount > 0) {
                recycler.getChildAt(0)?.requestFocus()
                didInitialFocus = true
            }
        }
    }

    private fun timeLabel(): String {
        val at = vm.homeFetchedAt
        val hhmm = SimpleDateFormat("HH:mm", Locale.getDefault())
        val last = if (at <= 0L) context.getString(R.string.home_last_refresh_never) else {
            val d = Calendar.getInstance().apply { timeInMillis = at }
            val now = Calendar.getInstance()
            val sameDay = d.get(Calendar.YEAR) == now.get(Calendar.YEAR) && d.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
            val day = if (sameDay) context.getString(R.string.home_day_today) else SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(at))
            context.getString(R.string.home_last_refresh, "$day " + hhmm.format(Date(at)))
        }
        val nowTxt = context.getString(R.string.home_now, hhmm.format(Date(System.currentTimeMillis())))
        return "$last · $nowTxt"
    }

    private fun showStatus(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
        recycler.visibility = if (adapter.itemCount == 0) View.INVISIBLE else View.VISIBLE
    }

    private class PosterImageView(context: Context) : androidx.appcompat.widget.AppCompatImageView(context) {
        init { scaleType = ImageView.ScaleType.FIT_XY }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(w, w * 4 / 3)
        }
    }

    private fun categoryRes(code: Int): Int = when (code) {
        1 -> R.string.tab_movie
        2 -> R.string.tab_tv
        3 -> R.string.tab_cartoon
        4 -> R.string.tab_sports
        9 -> R.string.tab_doco
        10 -> R.string.tab_variety
        29 -> R.string.tab_auto
        106 -> R.string.tab_child
        111 -> R.string.tab_art
        else -> 0
    }

    private fun badge(text: String, blue: Boolean): TextView = TextView(context).apply {
        this.text = text
        setTextColor(0xFFFFFFFF.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (blue) 14f else 13f)
        setBackgroundResource(if (blue) R.drawable.bg_badge_blue else R.drawable.bg_badge_dark)
        setPadding(dp(8), dp(3), dp(8), dp(3))
    }

    /** 全图铺满的卡片：高度按宽度 4:3，标题浮在图片底部，聚焦时整卡外圈加白框 */
    private class PosterCard(context: Context) : androidx.appcompat.widget.AppCompatImageView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(w, w * 4 / 3)
        }
    }

    private inner class CardAdapter(private val onClick: (VideoItem) -> Unit) : RecyclerView.Adapter<CardAdapter.VH>() {
        private var items: List<VideoItem> = emptyList()
        fun submit(data: List<VideoItem>) { if (data == items) return; items = data; notifyDataSetChanged() }

        inner class VH(val card: android.widget.FrameLayout, val poster: android.widget.ImageView, val title: TextView, val badges: LinearLayout, val border: View) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = android.widget.FrameLayout(context).apply {
                isFocusable = true; isFocusableInTouchMode = true
            }
            // 图片铺满整张卡（PosterCard 决定 4:3 高度）
            val poster = PosterCard(context).apply { scaleType = android.widget.ImageView.ScaleType.FIT_XY }
            card.addView(poster, android.widget.FrameLayout.LayoutParams(MATCH, MATCH))
            // 底部渐变遮罩，保证标题可读
            val scrim = View(context).apply { setBackgroundResource(R.drawable.legacy_scrim_bottom) }
            card.addView(scrim, android.widget.FrameLayout.LayoutParams(MATCH, dp(96), Gravity.BOTTOM))
            // 标题浮在图片上（底部）
            val title = TextView(context).apply {
                setTextColor(0xFFFFFFFF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); typeface = Typeface.DEFAULT_BOLD
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(12), 0, dp(12), dp(10))
            }
            card.addView(title, android.widget.FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
            // 右上角标（分类蓝 + 榜位深）
            val badges = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
            card.addView(badges, android.widget.FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).apply { topMargin = dp(8); marginEnd = dp(8) })
            // 聚焦外框（画在最上层）
            val border = View(context).apply { setBackgroundResource(R.drawable.legacy_card_border); visibility = View.GONE }
            card.addView(border, android.widget.FrameLayout.LayoutParams(MATCH, MATCH))
            card.setOnFocusChangeListener { _, has -> border.visibility = if (has) View.VISIBLE else View.GONE }
            val vh = VH(card, poster, title, badges, border)
            card.setOnClickListener { val p = vh.adapterPosition; if (p != RecyclerView.NO_POSITION) onClick(items[p]) }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            LegacyImage.load(item.thumbCover, holder.poster)
            holder.badges.removeAllViews()
            val cr = categoryRes(item.categoryType)
            if (cr != 0) holder.badges.addView(badge(context.getString(cr), true))
            if (item.badge.isNotBlank()) {
                holder.badges.addView(View(context), LinearLayout.LayoutParams(1, dp(4)))
                holder.badges.addView(badge(item.badge, false))
            }
        }

        override fun getItemCount(): Int = items.size
    }

    private class HGap(private val gap: Int) : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val pos = parent.getChildAdapterPosition(view)
            if (pos == RecyclerView.NO_POSITION) return
            val col = pos % GRID_COLUMNS
            outRect.left = if (col == 0) 0 else gap / 2
            outRect.right = if (col == GRID_COLUMNS - 1) 0 else gap / 2
            outRect.bottom = gap
        }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val GRID_COLUMNS = 5
    }
}
