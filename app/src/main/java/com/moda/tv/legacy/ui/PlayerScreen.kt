package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.moda.tv.R
import com.moda.tv.data.local.DecoderMode
import com.moda.tv.data.local.PlayerSpeedOptions
import com.moda.tv.model.Episode
import com.moda.tv.model.PlayerError
import com.moda.tv.ui.PlayerUi
import com.moda.tv.ui.TvViewModel
import com.moda.tv.ui.player.PlayerEngine
import com.moda.tv.ui.player.PlayerEngines

/**
 * 播放页（View 版，按 master 分层交互重做）。
 *
 * 六键（自绘 OSD 单一焦点索引，不混用原生焦点）：
 * - OSD 隐藏时：任意方向/确认键 → 先亮出 OSD；
 * - OSD 显示时：←→ 切换控制槽，确认 = 执行当前槽；槽：播放/暂停、-10s、+10s、清晰度、选集、倍速、返回；
 * - 选集槽：确认展开面板，面板内 ↑↓ 选集、确认播放、返回关面板；
 * - 返回分层：面板开着先关面板 → OSD 亮着先收 OSD → 都没有才退出播放页。
 * OSD 5 秒无操作自动收。
 */
class PlayerScreen(context: Context, vm: TvViewModel) : LegacyScreen(context, vm) {

    private var engine: PlayerEngine? = null
    private var startedUrl: String? = null
    private var lastError: PlayerError? = null

    private val surfaceView = SurfaceView(context)
    private val danmakuView = DanmakuView(context)
    private val osd = FrameLayout(context)
    private val topTitle = TextView(context)
    private val topQuality = TextView(context)
    private val timeText = TextView(context)
    private val progress = Bar(context)
    private val slotsRow = LinearLayout(context)
    private val statusText = TextView(context)

    private val panel = FrameLayout(context)
    private val panelList = LinearLayout(context)
    private val panelScroll = ScrollView(context)
    private var panelOpen = false
    private var panelIndex = 0
    private var panelEpisodes: List<Episode> = emptyList()

    private var osdVisible = false
    private var slotIndex = 0
    private var slotCount = 10
    private var speedIndex = 0

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { tickUi(); handler.postDelayed(this, 500) }
    }

    private fun ready(): PlayerUi.Ready? = vm.player as? PlayerUi.Ready

    init {
        setBackgroundColor(Color.BLACK)
        speedIndex = PlayerSpeedOptions.indexOfFirst { it.value == vm.playerSettings.value.speed }.let { if (it < 0) 0 else it }
        isFocusable = true
        isFocusableInTouchMode = true

        val content = FrameLayout(context)
        content.addView(surfaceView, FrameLayout.LayoutParams(MATCH, MATCH))
        content.addView(danmakuView, FrameLayout.LayoutParams(MATCH, MATCH))

        // OSD 容器
        osd.visibility = View.GONE
        val osdColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val topBar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(40), dp(20), dp(40), 0) }
        topTitle.setTextColor(Color.WHITE); topTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); topTitle.typeface = Typeface.DEFAULT_BOLD
        topQuality.setTextColor(0xFFCFD6E4.toInt()); topQuality.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        topBar.addView(topTitle, LinearLayout.LayoutParams(0, WRAP, 1f))
        topBar.addView(topQuality)
        osdColumn.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))
        osdColumn.addView(View(context), LinearLayout.LayoutParams(MATCH, 0, 1f))
        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(10), dp(40), dp(20))
            setBackgroundColor(0xD9101117.toInt())
        }
        bottom.addView(progress, LinearLayout.LayoutParams(MATCH, dp(6)))
        timeText.setTextColor(0xFFCFD6E4.toInt()); timeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); timeText.setPadding(0, dp(6), 0, dp(8))
        bottom.addView(timeText, LinearLayout.LayoutParams(MATCH, WRAP))
        slotsRow.orientation = LinearLayout.HORIZONTAL
        val slotsScroll = android.widget.HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = false; overScrollMode = OVER_SCROLL_NEVER
            addView(slotsRow)
        }
        bottom.addView(slotsScroll, LinearLayout.LayoutParams(MATCH, WRAP))
        statusText.setTextColor(0xFFFFD166.toInt()); statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); statusText.setPadding(0, dp(6), 0, 0)
        bottom.addView(statusText, LinearLayout.LayoutParams(MATCH, WRAP))
        osdColumn.addView(bottom, LinearLayout.LayoutParams(MATCH, WRAP))
        osd.addView(osdColumn, FrameLayout.LayoutParams(MATCH, MATCH))
        content.addView(osd, FrameLayout.LayoutParams(MATCH, MATCH))

        // 选集面板
        panel.visibility = View.GONE
        panel.setBackgroundColor(0xE60B0B0F.toInt())
        panel.addView(panelScroll, FrameLayout.LayoutParams(dp(520), MATCH, Gravity.CENTER))
        panelScroll.addView(panelList, ViewGroup.LayoutParams(MATCH, WRAP))
        content.addView(panel, FrameLayout.LayoutParams(MATCH, MATCH))

        addView(content, LinearLayout.LayoutParams(MATCH, MATCH))

        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { engine?.attachSurface(holder); startIfPossible() }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
        })
        handler.post(tick)
    }

    override fun refresh() {
        when (val st = vm.player) {
            is PlayerUi.Loading -> statusText.text = context.getString(R.string.core_player_preparing)
            is PlayerUi.Error -> { statusText.text = appErrorText(context, st.error); showOsd() }
            is PlayerUi.Ready -> {
                if (startedUrl != null && startedUrl != st.url) { engine?.release(); engine = null; startedUrl = null }
                if (engine == null) createEngine()
                startIfPossible()
                topTitle.text = buildString { append(st.title); if (st.episodeLabel.isNotBlank()) append("  ").append(st.episodeLabel) }
                topQuality.text = st.selectedTier?.let { tierText(context, it) }.orEmpty()
                danmakuView.updateData(vm.danmakuWindow, vm.playerSettings.value.danmakuEnabled, vm.playerSettings.value.danmakuSizeSp)
                buildSlots()
            }
        }
    }

    private fun createEngine() {
        engine = PlayerEngines.create(context, "ijk", vm.playerSettings.value.decoderMode == DecoderMode.Hardware).also { it.listener = listener }
    }

    private fun startIfPossible() {
        val st = ready() ?: return
        val e = engine ?: return
        if (startedUrl == st.url) return
        if (surfaceView.holder.surface == null || !surfaceView.holder.surface.isValid) return
        e.attachSurface(surfaceView.holder)
        e.start(st.url, !st.hlsUrl.isNullOrBlank(), st.startPositionMs, currentSpeed())
        startedUrl = st.url
        statusText.text = ""
        requestFocus()
    }

    private val listener = object : PlayerEngine.Listener {
        override fun onPlayingChanged(playing: Boolean) = Unit
        override fun onBufferingChanged(buffering: Boolean) { statusText.text = if (buffering) context.getString(R.string.core_loading) else "" }
        override fun onEnded() { vm.onEnded() }
        override fun onError(error: PlayerError) {
            lastError = error
            if (error is PlayerError.Source && vm.refreshPlayLink()) { statusText.text = context.getString(R.string.player_retrying); return }
            statusText.text = playerErrorText(context, error)
            showOsd()
        }
        override fun onVideoSizeChanged(width: Int, height: Int) = Unit
    }

    private fun tickUi() {
        val e = engine ?: return
        if (startedUrl == null) return
        val pos = e.positionMs; val dur = e.durationMs
        if (dur > 0L) { progress.set(pos.toFloat() / dur, e.bufferedMs.toFloat() / dur); timeText.text = fmt(pos) + " / " + fmt(dur) }
        vm.onProgress(pos, dur)
        danmakuView.updateClock(pos, e.isPlaying)
        if (osdVisible) { if (panelOpen) Unit }
    }

    private fun currentSpeed(): Float = PlayerSpeedOptions[speedIndex.coerceIn(0, PlayerSpeedOptions.lastIndex)].value

    private fun buildSlots() {
        slotsRow.removeAllViews()
        val st = ready()
        val s = vm.playerSettings.value
        val q = st?.selectedTier?.let { tierText(context, it) } ?: context.getString(R.string.player_quality)
        val labels = listOf(
            if (engine?.isPlaying == true) "⏸" else "▶",
            q,
            context.getString(R.string.player_episodes),
            PlayerSpeedOptions[speedIndex.coerceIn(0, PlayerSpeedOptions.lastIndex)].label,
            context.getString(R.string.player_danmaku),
            context.getString(R.string.player_aspect),
            context.getString(s.decoderMode.labelRes),
            "IJK",
            context.getString(R.string.player_intro),
            context.getString(R.string.player_outro),
        )
        slotCount = labels.size
        for ((i, label) in labels.withIndex()) {
            val tv = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                if (i == slotIndex) { setTextColor(LegacyColors.bg); setBackgroundResource(R.drawable.legacy_tab_focused) }
                else { setTextColor(LegacyColors.text); setBackgroundColor(0x33FFFFFF) }
            }
            slotsRow.addView(tv, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(8) })
        }
    }

    private fun showOsd() { osdVisible = true; osd.visibility = View.VISIBLE; buildSlots(); scheduleHide() }
    private fun hideOsd() { osdVisible = false; osd.visibility = View.GONE }
    private val hideRunnable = Runnable { if (!panelOpen) hideOsd() }
    private fun scheduleHide() { handler.removeCallbacks(hideRunnable); handler.postDelayed(hideRunnable, 5000) }

    private fun moveSlot(delta: Int) {
        slotIndex = (slotIndex + delta).coerceIn(0, slotCount - 1); buildSlots(); scheduleHide()
    }

    private fun activateSlot() {
        scheduleHide()
        when (slotIndex) {
            0 -> togglePlay()
            1 -> cycleTier()
            2 -> openEpisodePanel()
            3 -> cycleSpeed()
            4 -> toggleDanmaku()
            5 -> cycleAspect()
            6 -> cycleDecoder()
            7 -> { statusText.text = "IJK" }
            8 -> { vm.markIntro(); statusText.text = context.getString(R.string.player_mark_intro_saved) }
            9 -> { vm.markOutro(); statusText.text = context.getString(R.string.player_mark_outro_saved) }
        }
    }

    private fun toggleDanmaku() {
        val s = vm.playerSettings.value
        val next = s.copy(danmakuEnabled = !s.danmakuEnabled)
        vm.updatePlayerSettings(next)
        danmakuView.updateData(vm.danmakuWindow, next.danmakuEnabled, next.danmakuSizeSp)
        buildSlots()
    }

    private fun cycleAspect() {
        val s = vm.playerSettings.value
        val modes = com.moda.tv.data.local.AspectMode.entries
        val idx = modes.indexOfFirst { it == s.aspectMode }.let { if (it < 0) 0 else it }
        vm.updatePlayerSettings(s.copy(aspectMode = modes[(idx + 1) % modes.size]))
        buildSlots()
    }

    private fun cycleDecoder() {
        val s = vm.playerSettings.value
        val next = if (s.decoderMode == DecoderMode.Hardware) DecoderMode.Software else DecoderMode.Hardware
        vm.updatePlayerSettings(s.copy(decoderMode = next))
        buildSlots()
    }

    private fun togglePlay() { val e = engine ?: return; if (e.isPlaying) e.pause() else e.play(); buildSlots() }
    private fun seek(d: Long) { val e = engine ?: return; e.seekTo((e.positionMs + d).coerceAtLeast(0L)) }

    private fun cycleTier() {
        val st = ready() ?: return
        if (st.tiers.size <= 1) return
        val idx = st.tiers.indexOfFirst { it.fno == st.selectedTier?.fno }.let { if (it < 0) 0 else it }
        val next = st.tiers[(idx + 1) % st.tiers.size]
        vm.onTierChangeFromPlayer(next)
    }

    private fun cycleSpeed() { speedIndex = (speedIndex + 1) % PlayerSpeedOptions.size; engine?.setSpeed(currentSpeed()); buildSlots() }

    private fun openEpisodePanel() {
        val st = ready() ?: return
        panelEpisodes = st.episodes
        if (panelEpisodes.isEmpty()) return
        panelIndex = st.episodeIndex.coerceIn(0, panelEpisodes.lastIndex)
        panelOpen = true; panel.visibility = View.VISIBLE; osd.visibility = View.GONE
        rebuildPanel()
    }

    private fun rebuildPanel() {
        panelList.removeAllViews()
        for ((i, ep) in panelEpisodes.withIndex()) {
            panelList.addView(TextView(context).apply {
                text = context.getString(R.string.lib_episode_no, ep.index + 1)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setPadding(dp(20), dp(14), dp(20), dp(14))
                if (i == panelIndex) { setTextColor(LegacyColors.bg); setBackgroundResource(R.drawable.legacy_tab_focused) }
                else { setTextColor(LegacyColors.text); setBackgroundColor(0) }
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        panelScroll.post { panelScroll.scrollTo(0, (panelIndex * dp(50)).coerceAtLeast(0)) }
    }

    private fun closePanel() { panelOpen = false; panel.visibility = View.GONE; showOsd() }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (panelOpen) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { panelIndex = (panelIndex - 1).coerceAtLeast(0); rebuildPanel(); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { panelIndex = (panelIndex + 1).coerceAtMost(panelEpisodes.lastIndex); rebuildPanel(); true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    val st = ready(); val ep = panelEpisodes.getOrNull(panelIndex)
                    if (st != null && ep != null) { closePanel(); vm.selectEpisodeFromPlayer(st.cid, ep) }; true
                }
                KeyEvent.KEYCODE_BACK -> { closePanel(); true }
                else -> true
            }
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                if (osdVisible) { hideOsd(); true } else false   // 否则交回 Activity 出栈
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> { if (!osdVisible) { showOsd() } else moveSlot(-1); true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (!osdVisible) { showOsd() } else moveSlot(1); true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> { if (!osdVisible) showOsd(); true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (!osdVisible) showOsd() else activateSlot(); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun fmt(ms: Long): String { val t = (ms / 1000L).toInt(); return String.format("%02d:%02d", t / 60, t % 60) }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); requestFocus() }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(tick); handler.removeCallbacks(hideRunnable)
        engine?.release(); engine = null
        super.onDetachedFromWindow()
    }

    private class Bar(context: Context) : View(context) {
        private var played = 0f
        private var buffered = 0f
        private val track = Paint().apply { color = 0x33FFFFFF }
        private val buf = Paint().apply { color = 0x66FFFFFF }
        private val fill = Paint().apply { color = LegacyColors.accent }
        fun set(p: Float, b: Float) { played = p.coerceIn(0f, 1f); buffered = b.coerceIn(0f, 1f); invalidate() }
        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), track)
            c.drawRect(0f, 0f, width * buffered, height.toFloat(), buf)
            c.drawRect(0f, 0f, width * played, height.toFloat(), fill)
        }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
