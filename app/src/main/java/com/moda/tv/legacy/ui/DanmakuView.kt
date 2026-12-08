package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import com.moda.tv.model.Danmaku

/**
 * 弹幕层（View 版，对应 master 的 DanmakuOverlay）。
 *
 * 数据来自复用的 TvViewModel.danmakuWindow（按播放位置自动加载的窗口）。
 * 时钟用「基准位置 + 墙钟插值」：engine 位置每 500ms 才更新一次，直接画会一顿一顿。
 *
 * 分道避让：按 master 的思路——滚动弹幕按速度/宽度判断同一条轨道上前一条是否已让出位置，
 * 能塞就塞同轨、塞不下换下一轨，避免糊成一片。顶部/底部固定弹幕各自占道，4.2s 后淡出。
 */
class DanmakuView(context: Context) : View(context) {

    private var data: List<Danmaku> = emptyList()
    private var danmakuEnabled = true
    private var textSizeSp = 22f

    private var basePos = 0L
    private var baseWall = 0L
    private var playing = false

    private var maxLanes = 1
    private var lanes = IntArray(0)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val density = resources.displayMetrics.density

    private val scrollDur = 8000f
    private val fixedDur = 4200L
    private val fadeMs = 500f

    fun updateData(list: List<Danmaku>, en: Boolean, sizeSp: Float) {
        data = list; danmakuEnabled = en; textSizeSp = sizeSp
        computeLanes(); invalidate()
    }

    fun updateClock(positionMs: Long, isPlaying: Boolean) {
        basePos = positionMs; baseWall = SystemClock.elapsedRealtime(); playing = isPlaying
        invalidate()
    }

    private fun clock(): Long = basePos + if (playing) SystemClock.elapsedRealtime() - baseWall else 0L

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); computeLanes() }

    private fun computeLanes() {
        paint.textSize = textSizeSp * density
        val w = width.toFloat().takeIf { it > 0f } ?: resources.displayMetrics.widthPixels.toFloat()
        val h = height.toFloat().takeIf { it > 0f } ?: resources.displayMetrics.heightPixels.toFloat()
        val laneHeight = paint.textSize + 14f * density
        maxLanes = ((h * 0.72f) / laneHeight).toInt().coerceAtLeast(1)
        lanes = IntArray(data.size)
        val gap = 12f * density

        // 滚动弹幕：同轨上一条的尾部是否已经让出
        val lastStart = LongArray(maxLanes) { Long.MIN_VALUE / 4 }
        val lastWidth = FloatArray(maxLanes)
        val lastSpeed = FloatArray(maxLanes) { 1f }
        var topCount = 0
        var botCount = 0

        for ((i, dm) in data.withIndex()) {
            if (dm.mode == 1 || dm.mode == 2) {
                lanes[i] = if (dm.mode == 1) (topCount++ % maxLanes) else (botCount++ % maxLanes)
                continue
            }
            val tw = paint.measureText(dm.text)
            val speed = (w + tw) / scrollDur // px/ms
            var chosen = -1
            for (l in 0 until maxLanes) {
                val dt = dm.timeMs - lastStart[l]
                if (dt > 0 && dt * lastSpeed[l] >= lastWidth[l] + gap) { chosen = l; break }
            }
            if (chosen < 0) chosen = i % maxLanes
            lanes[i] = chosen
            lastStart[chosen] = dm.timeMs
            lastWidth[chosen] = tw
            lastSpeed[chosen] = speed
        }
    }

    private fun fixedAlpha(elapsed: Long): Float = when {
        elapsed < 0 -> 0f
        elapsed > fixedDur - fadeMs -> ((fixedDur - elapsed).toFloat() / fadeMs).coerceIn(0f, 1f)
        else -> 1f
    }

    override fun onDraw(canvas: Canvas) {
        if (!danmakuEnabled || data.isEmpty()) return
        val now = clock()
        val w = width.toFloat()
        val h = height.toFloat()
        paint.textSize = textSizeSp * density
        val laneHeight = paint.textSize + 14f * density

        for ((i, dm) in data.withIndex()) {
            val elapsed = now - dm.timeMs
            val lane = lanes.getOrElse(i) { i % maxLanes }
            val rgb = dm.color and 0xFFFFFF
            if (dm.mode == 1 || dm.mode == 2) {
                if (elapsed in 0..fixedDur) {
                    val a = (fixedAlpha(elapsed) * 255).toInt().coerceIn(0, 255)
                    paint.color = (a shl 24) or rgb or 0xFF000000.toInt()
                    val tw = paint.measureText(dm.text)
                    val yy = if (dm.mode == 1) laneHeight * (lane + 1) else h - laneHeight * (lane + 1)
                    canvas.drawText(dm.text, (w - tw) / 2f, yy, paint)
                }
            } else if (elapsed >= 0L && elapsed <= scrollDur.toLong()) {
                paint.color = rgb or 0xFF000000.toInt()
                val tw = paint.measureText(dm.text)
                val x = w - elapsed.toFloat() / scrollDur * (w + tw)
                canvas.drawText(dm.text, x, laneHeight * (lane + 1), paint)
            }
        }
        if (playing) postInvalidateOnAnimation()
    }
}
