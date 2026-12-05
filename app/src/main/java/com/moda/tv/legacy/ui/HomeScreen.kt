package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Typeface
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
 * 首页（View 版）。对齐 master HomeScreen 的信息结构：顶部 tab 栏 + 卡片墙 + 状态。
 * D-Pad：左右在 tab/动作条里移动，上下在工具条与卡片墙之间切换，确认进详情。
 */
class HomeScreen(context: Context, vm: TvViewModel) : LegacyScreen(context, vm) {

    private var didInitialFocus = false

    private val tabChips = LinkedHashMap<HomeTab, TextView>()
    private val adapter = CardAdapter { item ->
        vm.push(Dest.Detail(item.cid, item.title))
    }
    private val recycler = RecyclerView(context).apply {
        layoutManager = GridLayoutManager(context, 4)
        adapter = this@HomeScreen.adapter
        clipToPadding = false
        setPadding(0, dp(8), 0, dp(24))
    }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        textSize = 18f
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(24), dp(24), dp(24))
    }
    private val statusFrame = FrameLayout(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(LegacyColors.bg)

        // ---- 顶部工具条：tab + 动作 ----
        val toolbarRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        for (tab in HomeTab.entries) {
            val chip = makeChip(context.getString(tab.titleRes))
            chip.setOnClickListener { vm.selectHomeTab(tab) }
            tabChips[tab] = chip
            toolbarRow.addView(chip)
        }
        toolbarRow.addView(divider())
        toolbarRow.addView(actionChip(R.string.home_action_search) { vm.push(Dest.Search) })
        toolbarRow.addView(actionChip(R.string.home_action_history) { vm.push(Dest.History) })
        toolbarRow.addView(actionChip(R.string.home_action_favorites) { vm.push(Dest.Favorites) })
        toolbarRow.addView(actionChip(R.string.home_action_completed) { vm.push(Dest.Completed) })
        toolbarRow.addView(actionChip(R.string.home_action_settings) { vm.push(Dest.Settings) })
        toolbarRow.addView(actionChip(R.string.home_action_refresh) { vm.refreshHome() })

        val scroller = HorizontalScrollView(context).apply {
            isFillViewport = false
            addView(toolbarRow, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        addView(scroller, LinearLayout.LayoutParams(MATCH, WRAP))

        // ---- 内容 ----
        statusFrame.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))
        statusFrame.addView(status, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(statusFrame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        status.setOnClickListener {
            if (vm.homeError != null) vm.refreshAllHome("错误重试")
        }
    }

    override fun refresh() {
        // tab 选中态
        for ((tab, chip) in tabChips) {
            chip.setTextColor(if (tab == vm.homeTab) LegacyColors.accent else LegacyColors.textDim)
        }
        val feed = vm.homeFeeds[vm.homeTab]
        val items = feed?.items.orEmpty()
        adapter.submit(items)

        when {
            items.isNotEmpty() -> {
                status.visibility = View.GONE
                recycler.visibility = View.VISIBLE
            }
            vm.homeLoading -> {
                showStatus(context.getString(R.string.home_loading_tab))
            }
            vm.homeError != null -> {
                showStatus(appErrorText(context, vm.homeError!!) + "\n" + context.getString(R.string.core_retry))
            }
            else -> {
                showStatus(context.getString(R.string.home_empty_tab))
            }
        }
        // 首焦点：进首页把焦点落到第一张卡片（数据规模变化后重试几帧，避免被工具栏抢走）
        recycler.post {
            // 只在首次进入、且整屏还没有焦点时抢首焦点；否则每次状态刷新都会把焦点从工具条拽到卡片墙（踩过的坑）
            if (!didInitialFocus && findFocus() == null && recycler.childCount > 0 && adapter.itemCount > 0) {
                recycler.getChildAt(0)?.requestFocus()
                if (findFocus() != null) didInitialFocus = true
            }
        }
    }

    private fun showStatus(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
        recycler.visibility = if (adapter.itemCount == 0) View.INVISIBLE else View.VISIBLE
    }

    private fun makeChip(label: String): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.textDim)
        textSize = 16f
        setPadding(dp(14), dp(10), dp(14), dp(10))
        isFocusable = true
        isFocusableInTouchMode = true
        setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else 0) }
    }

    private fun actionChip(res: Int, onClick: () -> Unit): TextView =
        makeChip(context.getString(res)).apply { setOnClickListener { onClick() } }

    private fun divider(): View = View(context).apply {
        setBackgroundColor(0xFF2A2A33.toInt())
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(20)).apply { marginStart = dp(8); marginEnd = dp(8) }
    }

    private inner class CardAdapter(private val onClick: (VideoItem) -> Unit) : RecyclerView.Adapter<CardAdapter.VH>() {
        private var items: List<VideoItem> = emptyList()

        fun submit(data: List<VideoItem>) {
            if (data == items) return
            items = data
            notifyDataSetChanged()
        }

        inner class VH(val card: LinearLayout, val image: ImageView, val title: TextView) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                setPadding(dp(6), dp(6), dp(6), dp(6))
                setBackgroundColor(LegacyColors.surface)
            }
            val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            card.addView(image, LinearLayout.LayoutParams(MATCH, dp(104)))
            val title = TextView(context).apply {
                setTextColor(LegacyColors.text)
                textSize = 13f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(6), dp(6), dp(6), dp(4))
            }
            card.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
            card.setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
            val vh = VH(card, image, title)
            card.setOnClickListener {
                val pos = vh.adapterPosition
                if (pos != RecyclerView.NO_POSITION) onClick(items[pos])
            }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            LegacyImage.load(item.thumbCover, holder.image)
        }

        override fun getItemCount(): Int = items.size
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
