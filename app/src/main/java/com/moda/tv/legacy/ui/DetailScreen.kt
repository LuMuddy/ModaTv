package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.moda.tv.R
import com.moda.tv.legacy.ui.components.LegacyImage
import com.moda.tv.model.Episode
import com.moda.tv.model.LibraryEntry
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 详情页（View 版，按 master DetailScreen 高保真）。
 * 左海报(200dp, 3:4) + 右标题/播放 CTA/简介，选集为横向封面卡片轨道；配色字号对齐 ModaColors/TvTitle。
 */
class DetailScreen(context: Context, vm: TvViewModel, private val dest: Dest.Detail) : LegacyScreen(context, vm) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var lastRailSig = ""
    private var didFocusCta = false

    private val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = false; overScrollMode = OVER_SCROLL_NEVER }
    private val column = LinearLayout(context).apply { orientation = VERTICAL }
    private val cover = com.moda.tv.legacy.ui.components.RoundedImageView(context).apply {
        cornerDp = 14f
        scaleType = ImageView.ScaleType.CENTER_CROP
        setBackgroundResource(R.drawable.legacy_cover14)
    }
    private val titleView = TextView(context).apply {
        setTextColor(LegacyColors.text)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val favBtn = TextView(context)
    private val metaView = TextView(context).apply {
        setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setPadding(0, dp(4), 0, dp(8))
    }
    private val cta = TextView(context).apply {
        setTextColor(0xFFFFFFFF.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(32), dp(14), dp(32), dp(14))
        setBackgroundResource(R.drawable.legacy_cta)
        isFocusable = true
        isFocusableInTouchMode = true
    }
    private val descView = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        maxLines = 3
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(0, dp(12), 0, dp(4))
    }
    private val sectionTitle = TextView(context).apply {
        setTextColor(LegacyColors.text)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
        typeface = Typeface.DEFAULT_BOLD
    }
    private val sectionCount = TextView(context).apply {
        setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setPadding(dp(12), 0, 0, 0)
    }
    private val railRow = TrapRow(context)
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        gravity = Gravity.CENTER; setPadding(dp(24), dp(24), dp(24), dp(24))
    }

    init {
        setBackgroundColor(LegacyColors.bg)
        cta.id = View.generateViewId()

        // 页头：左海报 + 右信息
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(dp(48), dp(30), dp(48), dp(8))
        }
        header.addView(cover, LinearLayout.LayoutParams(dp(200), dp(267)))
        header.addView(View(context), LinearLayout.LayoutParams(dp(32), 1))
        val info = LinearLayout(context).apply { orientation = VERTICAL }
        val titleRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        info.addView(titleRow, LinearLayout.LayoutParams(MATCH, WRAP))
        info.addView(metaView, LinearLayout.LayoutParams(MATCH, WRAP))
        info.addView(cta, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(10) })
        info.addView(descView, LinearLayout.LayoutParams(MATCH, WRAP))
        info.addView(favBtn, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(12) })
        header.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        column.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))

        // 选集：标题 + 横向轨道
        val secRow = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), dp(20), dp(48), dp(8))
        }
        secRow.addView(sectionTitle); secRow.addView(sectionCount)
        column.addView(secRow, LinearLayout.LayoutParams(MATCH, WRAP))
        val railScroll = HorizontalScrollView(context).apply {
            isFillViewport = false
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            setPadding(dp(48), 0, dp(48), dp(24))
            clipToPadding = false
            addView(railRow, ViewGroup.LayoutParams(WRAP, WRAP))
        }
        column.addView(railScroll, LinearLayout.LayoutParams(MATCH, WRAP))
        column.addView(status, LinearLayout.LayoutParams(MATCH, WRAP))

        scroll.addView(column, ViewGroup.LayoutParams(MATCH, WRAP))
        addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        favBtn.setOnClickListener { toggleFavorite() }
        status.setOnClickListener { if (vm.detailError != null) vm.retryDetail() }

        scope.launch { vm.detailIsFavorite.collect { refresh() } }
        scope.launch { vm.detailResume.collect { refresh() } }
        scope.launch { vm.detailCompletedIndexes.collect { refresh() } }
    }

    override fun refresh() {
        val detail = vm.detail
        // 加载/错误态
        if (detail == null) {
            status.visibility = View.VISIBLE
            status.text = when {
                vm.detailError != null -> appErrorText(context, vm.detailError!!) + "\n" + context.getString(R.string.detail_retry)
                else -> context.getString(R.string.detail_loading)
            }
            return
        }
        status.visibility = View.GONE

        titleView.text = detail.title.ifBlank { context.getString(R.string.detail_untitled) }
        LegacyImage.loadRaw(detail.cover, cover)
        metaView.visibility = View.GONE
        metaView.text = buildString {
            detail.category?.takeIf { it.isNotBlank() }?.let { append(it) }
            detail.actors?.takeIf { it.isNotEmpty() }?.let { if (isNotEmpty()) append(" · "); append(it.joinToString(" ")) }
        }
        descView.text = detail.description
        descView.visibility = if (detail.description.isBlank()) View.GONE else View.VISIBLE

        val fav = vm.detailIsFavorite.value
        favBtn.text = if (fav) "♥" else "♡"
        styleChip(favBtn, dp(56), dp(56))
        favBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)

        val episodes = detail.episodes
        val resume = vm.detailResume.value
        val completed = vm.detailCompletedIndexes.value
        val resumeIndex = episodes.indexOfFirst { resume.vid.isNotBlank() && it.vid == resume.vid }
            .takeIf { it >= 0 } ?: resume.episodeIndex.takeIf { it in episodes.indices } ?: -1
        val ctaTarget = episodes.getOrNull(resumeIndex) ?: episodes.firstOrNull()

        cta.text = if (resumeIndex >= 0 && resume.positionMs > 0L) {
            context.getString(R.string.detail_continue_play, fmt(resume.positionMs))
        } else context.getString(R.string.detail_play)
        cta.text = "▶ " + cta.text
        cta.setOnClickListener { ctaTarget?.let { play(it) } }
        cta.setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_cta_focus else R.drawable.legacy_cta)
        }
        cta.visibility = if (episodes.isEmpty()) View.GONE else View.VISIBLE
        // master：详情首焦点永远是主按钮；历史落点只滚轨道、不抢焦点
        if (!didFocusCta && cta.visibility == View.VISIBLE) {
            didFocusCta = true
            cta.post { cta.requestFocus() }
        }

        sectionTitle.text = context.getString(R.string.detail_episodes_title)
        sectionCount.text = context.getString(R.string.detail_episode_count, episodes.size)

        val sig = episodes.joinToString("|") { "${it.vid}:${it.index}" } + "#" + completed.hashCode() + "#" + resumeIndex
        if (sig != lastRailSig) {
            lastRailSig = sig
            rebuildRail(episodes, completed, resumeIndex)
        }
    }

    private fun rebuildRail(episodes: List<Episode>, completed: Set<Int>, resumeIndex: Int) {
        railRow.removeAllViews()
        railRow.upProvider = { cta }
        railRow.downProvider = { null }
        var first: View? = null
        for ((i, ep) in episodes.withIndex()) {
            val chip = buildEpisodeChip(ep, completed.contains(ep.index), i == resumeIndex)
            chip.nextFocusUpId = cta.id
            if (i == 0) first = chip
            railRow.addView(chip, LinearLayout.LayoutParams(if (ep.summary.isNotBlank()) dp(190) else WRAP, WRAP).apply { marginEnd = dp(14) })
        }
        cta.nextFocusDownId = first?.id ?: View.NO_ID
    }

    private fun isTrailer(ep: Episode): Boolean =
        listOf("预告片", "预告", "花絮", "彩蛋", "片头", "片尾", "宣传片", "片花").any { ep.label.contains(it) }

    private fun miniBadge(text: String, color: Int): TextView = TextView(context).apply {
        this.text = text
        setTextColor(0xFFFFFFFF.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setBackgroundColor(color)
        setPadding(dp(6), dp(1), dp(6), dp(1))
        setMarginsCompat(dp(6), 0)
    }

    private fun TextView.setMarginsCompat(l: Int, r: Int) {
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { setPadding(0, 0, 0, 0); marginStart = l; marginEnd = r }
    }

    private fun buildEpisodeChip(ep: Episode, completed: Boolean, resume: Boolean): View {
        val card = LinearLayout(context).apply {
            id = View.generateViewId()
            orientation = VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundResource(if (resume) R.drawable.bg_ep_selected else R.drawable.legacy_card_normal)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        val labelRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        labelRow.addView(TextView(context).apply {
            text = context.getString(R.string.lib_episode_no, ep.index + 1)
            setTextColor(if (resume) 0xFFFFFFFF.toInt() else LegacyColors.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (ep.isVip) labelRow.addView(miniBadge("VIP", 0xFFE0A32E.toInt()))
        if (isTrailer(ep)) labelRow.addView(miniBadge("预告", 0xFF3D5AB8.toInt()))
        if (completed) labelRow.addView(miniBadge("✓", 0xFF37C26E.toInt()))
        card.addView(labelRow, LinearLayout.LayoutParams(MATCH, WRAP))
        if (ep.summary.isNotBlank()) {
            card.addView(TextView(context).apply {
                text = ep.summary
                setTextColor(if (resume) 0xCCFFFFFF.toInt() else LegacyColors.textDim)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        card.setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_card_focused else if (resume) R.drawable.bg_ep_selected else R.drawable.legacy_card_normal)
        }
        card.setOnClickListener { play(ep) }
        return card
    }

    private class GlobalPos(val ep: Episode)

    private fun styleChip(tv: TextView, w: Int, h: Int) {
        tv.setTextColor(LegacyColors.text)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        tv.gravity = Gravity.CENTER
        tv.isFocusable = true
        tv.isFocusableInTouchMode = true
        tv.setBackgroundResource(R.drawable.legacy_icon_normal)
        tv.layoutParams = LinearLayout.LayoutParams(w, h)
        tv.setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_icon_focused else R.drawable.legacy_icon_normal)
            (v as TextView).setTextColor(if (has) LegacyColors.bg else LegacyColors.text)
        }
    }

    private fun play(ep: Episode) {
        vm.push(Dest.Player(dest.cid, ep.vid, dest.title, ep.index))
    }

    private fun toggleFavorite() {
        val series = vm.detail ?: return
        vm.toggleFavorite(
            LibraryEntry(
                cid = series.cid,
                vid = series.episodes.firstOrNull()?.vid.orEmpty(),
                title = series.title,
                cover = series.cover,
                episodeIndex = 0, positionMs = 0, durationMs = 0,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun fmt(ms: Long): String {
        val t = (ms / 1000L).toInt()
        return String.format("%02d:%02d", t / 60, t % 60)
    }

    override fun onDetachedFromWindow() {
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
