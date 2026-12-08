package com.moda.tv.legacy.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 图片加载组件（View 版，对应 master 的 ui/components/RemoteImage.kt）。
 *
 * 放在 components 而不是屏幕层：AGENTS.md 要求「屏幕层不碰 OkHttp」——图片加载是唯一需要
 * 直接出网的展示组件，收敛到 components 一处，屏幕只调 [LegacyImage.load]，不持有 OkHttpClient。
 * 不引 Glide/Coil：一把 LruCache + OkHttp 足够（引入前先回答现有手写缺什么——不缺）。
 */
object LegacyImage {

    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val client by lazy { OkHttpClient.Builder().build() }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    fun load(url: String, view: ImageView, placeholderColor: Int = 0xFF15151C.toInt()) {
        loadImpl(url, view, placeholderColor, preRound = true)
    }

    /** 给 RoundedImageView 用：位图原样设置，圆角由 View 绘制时按 dp 裁（避免缩放导致半径不一致）。 */
    fun loadRaw(url: String, view: ImageView, placeholderColor: Int = 0xFF15151C.toInt()) {
        loadImpl(url, view, placeholderColor, preRound = false)
    }

    private fun loadImpl(url: String, view: ImageView, placeholderColor: Int, preRound: Boolean) {
        view.tag = url
        view.setImageDrawable(null)
        view.setBackgroundColor(placeholderColor)
        if (url.isBlank()) return
        cache.get(url)?.let {
            if (preRound) setRounded(view, it) else view.setImageBitmap(it)
            return
        }
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { fetch(url) }
            if (bmp != null && view.tag == url) {
                cache.put(url, bmp)
                if (preRound) setRounded(view, bmp) else view.setImageBitmap(bmp)
            }
        }
    }

    private fun setRounded(view: ImageView, bmp: Bitmap) {
        // 直接把位图裁成圆角（软件 Canvas），API19+ 都稳；ImageView 缩放已圆角的位图，圆角不会被吃掉
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) { view.setImageBitmap(bmp); return }
        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val r = 12f * view.resources.displayMetrics.density
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, paint)
        view.setImageBitmap(output)
    }

    private fun fetch(url: String): Bitmap? {
        return try {
            client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body()?.bytes() ?: return null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } catch (t: Throwable) {
            null
        }
    }
}
