package com.moda.tv.legacy.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.moda.tv.R
import com.moda.tv.model.Episode
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 详情页（View 版）：简介 + 选集网格 + 收藏/续播落点 + D-Pad。
 * 数据全部来自复用的 TvViewModel（detail/detailLoading/detailError 走 LegacyStateBus，
 * 收藏/续播/已看完是 StateFlow，这里收集后刷新）。
 */
class DetailScreen(context: Context, vm: TvViewModel, private val dest: Dest.Detail) : LegacyScreen(context, vm) {

    private var didInitialFocus = false

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val titleView = TextView(context).apply {
        setTextColor(LegacyColors.text)
        textSize = 24f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(12), 0, 0, 0)
    }
    private val favBtn = chip(context.getString(R.string.home_action_favorites))
    private val descView = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        textSize = 14f
        maxLines = 3
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(12), dp(6), dp(12), dp(6))
    }
    private val metaView = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        textSize = 13f
        setPadding(dp(12), 0, dp(12), dp(6))
    }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        textSize = 16f
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(16), dp(24), dp(16))
    }
    private val adapter = EpisodeAdapter { ep -> vm.push(Dest.Player(dest.cid, ep.vid, dest.title, ep.index)) }
    private val recycler = RecyclerView(context).apply {
        layoutManager = GridLayoutManager(context, 6)
        adapter = this@DetailScreen.adapter
        setPadding(dp(8), dp(4), dp(8), dp(24))
        clipToPadding = false
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(LegacyColors.bg)

        val topBar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(16), dp(16), 0) }
        val back = chip(context.getString(R.string.search_back)) { vm.pop() }
        topBar.addView(back)
        topBar.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        topBar.addView(favBtn)
        addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(descView, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(metaView, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(status, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(recycler, LinearLayout.LayoutParams(MATCH, 0, 1f))

        favBtn.setOnClickListener { toggleFavorite() }
        status.setOnClickListener { if (vm.detailError != null) vm.retryDetail() }

        // 这三个是 StateFlow（不经过 LegacyStateBus），收集后主动刷新收藏态/落点/角标
        scope.launch { vm.detailIsFavorite.collect { refresh() } }
        scope.launch { vm.detailResume.collect { refresh() } }
        scope.launch { vm.detailCompletedIndexes.collect { refresh() } }
    }

    override fun refresh() {
        val detail = vm.detail
        titleView.text = detail?.title ?: dest.title
        descView.text = detail?.description.orEmpty()
        descView.visibility = if (descView.text.isBlank()) View.GONE else View.VISIBLE
        val meta = buildString {
            detail?.category?.takeIf { it.isNotBlank() }?.let { append(it) }
            detail?.actors?.takeIf { it.isNotEmpty() }?.let { if (isNotEmpty()) append(" · "); append(it.joinToString(" ")) }
        }
        metaView.text = meta
        metaView.visibility = if (meta.isBlank()) View.GONE else View.VISIBLE

        val fav = vm.detailIsFavorite.value
        favBtn.text = context.getString(R.string.home_action_favorites) + if (fav) " ✓" else ""

        val episodes = detail?.episodes.orEmpty()
        val resume = vm.detailResume.value
        val completed = vm.detailCompletedIndexes.value
        adapter.submit(episodes, completed, resume.vid, resume.episodeIndex, resume.positionMs)

        when {
            vm.detailLoading && episodes.isEmpty() -> {
                status.visibility = View.VISIBLE
                status.text = context.getString(R.string.detail_loading)
            }
            vm.detailError != null && episodes.isEmpty() -> {
                status.visibility = View.VISIBLE
                status.text = appErrorText(context, vm.detailError!!) + "\n" + context.getString(R.string.detail_retry)
            }
            episodes.isEmpty() -> {
                status.visibility = View.VISIBLE
                status.text = context.getString(R.string.detail_no_episodes)
            }
            else -> status.visibility = View.GONE
        }
        recycler.post {
            if (!didInitialFocus && findFocus() == null && recycler.childCount > 0 && episodes.isNotEmpty()) {
                recycler.getChildAt(0)?.requestFocus()
                if (findFocus() != null) didInitialFocus = true
            }
        }
    }

    private fun toggleFavorite() {
        val series = vm.detail ?: return
        vm.toggleFavorite(
            com.moda.tv.model.LibraryEntry(
                cid = series.cid,
                vid = series.episodes.firstOrNull()?.vid.orEmpty(),
                title = series.title,
                cover = series.cover,
                episodeIndex = 0,
                positionMs = 0,
                durationMs = 0,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    override fun onDetachedFromWindow() {
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private fun chip(label: String, onClick: (() -> Unit)? = null): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.text)
        textSize = 15f
        setPadding(dp(16), dp(10), dp(16), dp(10))
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(LegacyColors.surface)
        setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
        if (onClick != null) setOnClickListener { onClick() }
    }

    private fun fmt(ms: Long): String {
        val t = (ms / 1000L).toInt()
        return String.format("%02d:%02d", t / 60, t % 60)
    }

    private inner class EpisodeAdapter(private val onClick: (Episode) -> Unit) : RecyclerView.Adapter<EpisodeAdapter.VH>() {
        private var items: List<Episode> = emptyList()
        private var completed: Set<Int> = emptySet()
        private var resumeVid: String = ""
        private var resumeIndex: Int = -1
        private var resumePosMs: Long = 0L

        fun submit(list: List<Episode>, done: Set<Int>, rVid: String, rIndex: Int, rPos: Long) {
            items = list
            completed = done
            resumeVid = rVid
            resumeIndex = rIndex
            resumePosMs = rPos
            notifyDataSetChanged()
        }

        inner class VH(val view: TextView) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(context).apply {
                setTextColor(LegacyColors.text)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(14), dp(10), dp(14))
                isFocusable = true
                isFocusableInTouchMode = true
                setBackgroundColor(LegacyColors.surface)
            }
            tv.setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
            val vh = VH(tv)
            tv.setOnClickListener {
                val pos = vh.adapterPosition
                if (pos != RecyclerView.NO_POSITION) onClick(items[pos])
            }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ep = items[position]
            val done = completed.contains(ep.index)
            val resume = (ep.vid.isNotBlank() && ep.vid == resumeVid) || (resumeVid.isBlank() && ep.index == resumeIndex)
            holder.view.text = buildString {
                append(ep.label)
                if (resume) append(" · ").append(context.getString(R.string.detail_continue_play, fmt(resumePosMs)))
                if (done) append(" ").append(context.getString(R.string.lib_done_badge))
            }
            holder.view.setTextColor(if (resume) LegacyColors.accent else LegacyColors.text)
        }

        override fun getItemCount(): Int = items.size
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
