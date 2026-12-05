package com.moda.tv.legacy.ui

import android.graphics.Bitmap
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
 * 极简图片加载器（View 版）。
 *
 * master 用 Compose 的 RemoteImage 手搓 OkHttp 加载；这里同理手搓，不引 Glide/Coil（AGENTS.md：
 * 引入新依赖前先回答现有手写实现缺什么——图片加载一把 LruCache 足够）。
 *
 * 复用到所有列表/详情/首页卡片：传 url + ImageView，异步拉、内存缓存、view 被复用后不串图。
 */
object LegacyImage {

    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val client by lazy { OkHttpClient.Builder().build() }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    fun load(url: String, view: ImageView, placeholderColor: Int = 0xFF15151C.toInt()) {
        // tag 记住这个 imageview 当前该显示的 url：复用后回来的旧请求据此丢弃，避免串图
        view.tag = url
        view.setImageDrawable(null)
        view.setBackgroundColor(placeholderColor)
        if (url.isBlank()) return
        cache.get(url)?.let {
            view.setImageBitmap(it)
            return
        }
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { fetch(url) }
            if (bmp != null && view.tag == url) {
                cache.put(url, bmp)
                view.setImageBitmap(bmp)
            }
        }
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
