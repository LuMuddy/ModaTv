package com.moda.tv.legacy.ui

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.moda.tv.R
import com.moda.tv.data.local.DecoderMode
import com.moda.tv.model.PlayerError
import com.moda.tv.ui.PlayerUi
import com.moda.tv.ui.TvViewModel
import com.moda.tv.ui.player.PlayerEngine
import com.moda.tv.ui.player.PlayerEngines

/**
 * 播放页（View 版）：SurfaceView + IJK 内核 + 最小 OSD（进度/播放暂停/快进快退）。
 *
 * 遥控器六键（先定语义再画）：
 * - 确认：播放/暂停
 * - 左/右：-10s / +10s
 * - 上/下：本切片暂不接管（后续 P4 展开 OSD 面板）
 * - 返回：交给 MainActivity 的统一返回链（先 flush 进度再出栈）
 *
 * 关键：整个屏幕是单一焦点源（OSD 控件都不 focusable），按键只在根 View 的 onKeyDown 处理，
 * 避免「两套焦点互相抢键」。
 */
class PlayerScreen(context: android.content.Context, vm: TvViewModel) : LegacyScreen(context, vm) {

    private var engine: PlayerEngine? = null
    private var startedUrl: String? = null

    private val surfaceView = SurfaceView(context)

    private val titleText = TextView(context).apply {
        setTextColor(Color.WHITE); textSize = 18f
        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val qualityText = TextView(context).apply { setTextColor(0xFFB8C0D0.toInt()); textSize = 15f }
    private val progressText = TextView(context).apply { setTextColor(0xFFCFD6E4.toInt()); textSize = 14f; setPadding(0, dp(6), 0, 0) }
    private val statusText = TextView(context).apply { setTextColor(0xFFFFD166.toInt()); textSize = 15f; setPadding(0, dp(6), 0, 0) }
    private val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            tickUi()
            handler.postDelayed(this, 500)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        isFocusable = true
        isFocusableInTouchMode = true

        val content = FrameLayout(context)
        content.addView(surfaceView, FrameLayout.LayoutParams(MATCH, MATCH))

        val overlay = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(40), dp(24), dp(40), dp(28))
            setBackgroundColor(0x66000000)
        }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(titleText, LinearLayout.LayoutParams(0, WRAP, 1f))
        top.addView(qualityText)
        overlay.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        overlay.addView(View(context), LinearLayout.LayoutParams(MATCH, 0, 1f))
        overlay.addView(progressBar, LinearLayout.LayoutParams(MATCH, WRAP))
        overlay.addView(progressText, LinearLayout.LayoutParams(MATCH, WRAP))
        overlay.addView(statusText, LinearLayout.LayoutParams(MATCH, WRAP))

        content.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(content, LinearLayout.LayoutParams(MATCH, MATCH))

        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                engine?.attachSurface(holder)
                startEngineIfPossible()
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
        })

        handler.post(tick)
    }

    override fun refresh() {
        when (val st = vm.player) {
            is PlayerUi.Loading -> {
                statusText.text = context.getString(R.string.core_player_preparing)
            }
            is PlayerUi.Error -> {
                statusText.text = appErrorText(context, st.error)
            }
            is PlayerUi.Ready -> {
                titleText.text = buildString {
                    append(st.title)
                    if (st.episodeLabel.isNotBlank()) append("  ").append(st.episodeLabel)
                }
                qualityText.text = st.selectedTier?.let { tierText(context, it) }.orEmpty()
                // 换链（换档位/续播）要重建引擎：IJK 同一实例重设 dataSource 不可靠
                if (startedUrl != null && startedUrl != st.url) {
                    engine?.release(); engine = null; startedUrl = null
                }
                if (engine == null) createEngine()
                startEngineIfPossible()
            }
        }
    }

    private fun createEngine() {
        val settings = vm.playerSettings.value
        engine = PlayerEngines.create(context, "ijk", settings.decoderMode == DecoderMode.Hardware).also {
            it.listener = listener
        }
    }

    private fun startEngineIfPossible() {
        val st = vm.player as? PlayerUi.Ready ?: return
        val e = engine ?: return
        if (startedUrl == st.url) return
        if (surfaceView.holder.surface == null || !surfaceView.holder.surface.isValid) return
        e.attachSurface(surfaceView.holder)
        e.start(st.url, !st.hlsUrl.isNullOrBlank(), st.startPositionMs, vm.playerSettings.value.speed)
        startedUrl = st.url
        statusText.text = ""
        requestFocus()
    }

    private val listener = object : PlayerEngine.Listener {
        override fun onPlayingChanged(playing: Boolean) = Unit
        override fun onBufferingChanged(buffering: Boolean) {
            statusText.text = if (buffering) context.getString(R.string.core_loading) else ""
        }
        override fun onEnded() {
            vm.onEnded()
        }
        override fun onError(error: PlayerError) {
            statusText.text = playerErrorText(context, error)
        }
        override fun onVideoSizeChanged(width: Int, height: Int) = Unit
    }

    private fun tickUi() {
        val e = engine ?: return
        if (startedUrl == null) return
        val pos = e.positionMs
        val dur = e.durationMs
        if (dur > 0L) {
            progressBar.progress = ((pos * 1000L) / dur).toInt().coerceIn(0, 1000)
            progressText.text = fmt(pos) + " / " + fmt(dur)
        }
        // 进度回传 ViewModel：落历史、判完成线都靠它（节流/完成判定在 VM 内）
        vm.onProgress(pos, dur)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE -> {
            togglePlay(); true
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> { seek(-10_000L); true }
        KeyEvent.KEYCODE_DPAD_RIGHT -> { seek(10_000L); true }
        else -> super.onKeyDown(keyCode, event)
    }

    private fun togglePlay() {
        val e = engine ?: return
        if (e.isPlaying) e.pause() else e.play()
    }

    private fun seek(deltaMs: Long) {
        val e = engine ?: return
        e.seekTo((e.positionMs + deltaMs).coerceAtLeast(0L))
    }

    private fun fmt(ms: Long): String {
        val total = (ms / 1000L).toInt()
        return String.format("%02d:%02d", total / 60, total % 60)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(tick)
        engine?.release()
        engine = null
        super.onDetachedFromWindow()
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
