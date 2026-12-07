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

/**
 * 首页（View 版，按 master HomeScreen 高保真 + 六键交互对齐）。
 *
 * 六键语义（与 master 一致）：
 * - 工具栏图标 ←→ 移动；↓ → 当前选中 tab。
 * - tab 栏 ←→「扫过即切」；↑ → 工具栏；↓ → 网格首卡。
 * - 网格：首焦点第一张卡；←→/↓ 在网格内，不逃逸；首行 ↑ → 当前选中 tab。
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
        setPadding(dp(40), dp(8), dp(40), dp(24))
        addItemDecoration(HGap(dp(10)))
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

    /** 显式焦点路由，杜绝几何搜索乱跳。 */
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
            setPadding(dp(48), dp(14), dp(48), dp(4))
        }
        row.addView(TextView(context).apply {
            text = "ModaTv"
            setTextColor(LegacyColors.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.DEFAULT_BOLD
        })
        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(iconButton(android.R.drawable.ic_menu_rotate) { vm.refreshHome() })
        row.addView(iconButton(android.R.drawable.ic_menu_search) { vm.push(Dest.Search) })
        row.addView(iconButton(android.R.drawable.ic_menu_recent_history) { vm.push(Dest.History) })
        row.addView(iconButton(android.R.drawable.ic_menu_myplaces) { vm.push(Dest.Favorites) })
        row.addView(iconButton(android.R.drawable.ic_menu_agenda) { vm.push(Dest.Completed) })
        row.addView(iconButton(android.R.drawable.ic_menu_manage) { vm.push(Dest.Settings) })
        return row
    }

    private fun iconButton(iconRes: Int, onClick: () -> Unit): ImageView {
        val size = dp(40)
        val iv = ImageView(context).apply {
            id = View.generateViewId()
            setImageResource(iconRes)
            setColorFilter(LegacyColors.text)
            setBackgroundResource(R.drawable.legacy_icon_normal)
            setPadding(dp(9), dp(9), dp(9), dp(9))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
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
        tabsRow = TrapRow(context).apply { setPadding(dp(40), dp(6), dp(40), dp(6)); gravity = Gravity.CENTER_VERTICAL }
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
                if (has) vm.selectHomeTab(tab)   // master：scan-to-switch
            }
            tabChips[tab] = chip
            tabsRow.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(10) })
        }
        return HorizontalScrollView(context).apply {
            isFillViewport = false
            addView(tabsRow, ViewGroup.LayoutParams(WRAP, WRAP))
        }
    }

    private fun paintTab(tab: HomeTab, tv: TextView, focused: Boolean) {
        when {
            focused -> { tv.setBackgroundResource(R.drawable.legacy_tab_focused); tv.setTextColor(LegacyColors.bg) }
            tab == vm.homeTab -> { tv.setBackgroundResource(R.drawable.legacy_tab_selected); tv.setTextColor(LegacyColors.text) }
            else -> { tv.setBackgroundColor(0); tv.setTextColor(LegacyColors.textDim) }
        }
    }

    override fun refresh() {
        for ((tab, chip) in tabChips) paintTab(tab, chip, chip.hasFocus())
        for (iv in iconViews) iv.nextFocusDownId = selectedTabView()?.id ?: View.NO_ID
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

    private fun showStatus(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
        recycler.visibility = if (adapter.itemCount == 0) View.INVISIBLE else View.VISIBLE
    }

    private class PosterImageView(context: Context) : ImageView(context) {
        init {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundResource(R.drawable.legacy_poster_round)
            clipToOutline = true
        }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(w, w * 4 / 3)
        }
    }

    private inner class CardAdapter(private val onClick: (VideoItem) -> Unit) : RecyclerView.Adapter<CardAdapter.VH>() {
        private var items: List<VideoItem> = emptyList()

        fun submit(data: List<VideoItem>) {
            if (data == items) return
            items = data
            notifyDataSetChanged()
        }

        inner class VH(val card: LinearLayout, val poster: ImageView, val title: TextView) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = LinearLayout(context).apply {
                orientation = VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                setBackgroundResource(R.drawable.legacy_card_normal)
            }
            val poster = PosterImageView(context)
            card.addView(poster, LinearLayout.LayoutParams(MATCH, WRAP))
            val title = TextView(context).apply {
                setTextColor(LegacyColors.text)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(12), dp(8), dp(12), dp(10))
            }
            card.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
            card.setOnFocusChangeListener { v, has ->
                v.setBackgroundResource(if (has) R.drawable.legacy_card_focused else R.drawable.legacy_card_normal)
            }
            val vh = VH(card, poster, title)
            card.setOnClickListener {
                val pos = vh.adapterPosition
                if (pos != RecyclerView.NO_POSITION) onClick(items[pos])
            }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            LegacyImage.load(item.thumbCover, holder.poster)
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
        }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val GRID_COLUMNS = 5
    }
}
