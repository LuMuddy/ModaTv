package com.moda.tv.ui.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.SurfaceHolder
import tv.danmaku.ijk.media.player.IMediaPlayer
import tv.danmaku.ijk.media.player.IjkMediaPlayer
import com.moda.tv.model.PlayerError

/**
 * 播放器内核抽象层（4.4 分支：IJK-only）。
 *
 * 上层（PlayerView / TvViewModel）只依赖这个接口，换内核不动 UI。
 *
 * 为什么 4.4 分支砍掉 media3/ExoPlayer 只留 IJK：
 * - media3 官方要求 API 21+，4.4 上不可靠；
 * - IJK 的软解打包在 libijkffmpeg.so 里，不依赖系统是否带软件解码器，
 *   老盒子的格式兼容性明显更好（这正是老电视盒子最需要的）。
 * - IJK 同时支持 mediacodec 硬解，新机器也不吃亏。
 *
 * 参数刻意全部用 Boolean / String / 原生类型，不引用 data.local 里的 PlayerCore / DecoderMode，
 * 两侧可独立演进；「core 字符串」「decoder 枚举 → hardware Boolean」的映射留在上层做。
 */
interface PlayerEngine {

    /**
     * 起播。
     * [hls] 在 IJK 下无需分支（ffmpeg 自己嗅探），保留参数是为了接口稳定。
     */
    fun start(url: String, hls: Boolean, startMs: Long, speed: Float)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun setSpeed(speed: Float)

    /** 0f..1f，按线性音量换算 */
    fun setVolume(volume: Float)

    /** IJK 把画面渲染到 SurfaceHolder 上。其它实现是空体，签名保留让上层无需分支。 */
    fun attachSurface(holder: Any?)

    val positionMs: Long
    val durationMs: Long
    val bufferedMs: Long
    val isPlaying: Boolean

    /** 幂等；调用后 [listener] 被清空，不再有任何回调 */
    fun release()

    var listener: Listener?

    interface Listener {
        fun onPlayingChanged(playing: Boolean)
        fun onBufferingChanged(buffering: Boolean)
        fun onEnded()

        /** 失败原因只给错误码，不给文案（文案由上层按语言取资源） */
        fun onError(error: PlayerError)

        fun onVideoSizeChanged(width: Int, height: Int)
    }
}

/**
 * IJK 的 what/extra → 结构化播放错误。
 * what 里只有 MEDIA_ERROR_* 这几码有可行动的含义；其余归 Unknown。what/extra 原样塞进 detail，只进日志。
 */
private fun classifyIjkError(what: Int, extra: Int): PlayerError {
    val detail = "what=$what extra=$extra"
    return when (what) {
        IMediaPlayer.MEDIA_ERROR_IO,
        IMediaPlayer.MEDIA_ERROR_MALFORMED,
        IMediaPlayer.MEDIA_ERROR_UNSUPPORTED,
        IMediaPlayer.MEDIA_ERROR_TIMED_OUT,
        IMediaPlayer.MEDIA_ERROR_NOT_VALID_FOR_PROGRESSIVE_PLAYBACK,
        -> PlayerError.Source(detail)

        else -> PlayerError.Unknown(detail)
    }
}

/**
 * 引擎工厂。IJK 的类/so 缺失时会抛 UnsatisfiedLinkError / NoClassDefFoundError，
 * 集中在一处做「探测 + 兜底」，保证上层永远拿得到一个不会崩的引擎。
 */
object PlayerEngines {

    private const val TAG = "PlayerEngines"

    private const val IJK_PLAYER_CLASS = "tv.danmaku.ijk.media.player.IjkMediaPlayer"

    /** 探测结果只算一次（进程内不会变） */
    private val ijkAvailable: Boolean by lazy { probeIjk() }

    private fun probeIjk(): Boolean = try {
        Class.forName(IJK_PLAYER_CLASS, true, PlayerEngines::class.java.classLoader)
        true
    } catch (t: Throwable) {
        Log.w(TAG, "IJK 不可用：${t.javaClass.simpleName}: ${t.message}")
        false
    }

    /**
     * 当前包里 IJK 是否真的可用：实际构造一次再立刻 release，证明三件 so 都齐（只付一次开销）。
     */
    fun isIjkAvailable(): Boolean {
        if (!ijkAvailable) return false
        return nativeProbe
    }

    private val nativeProbe: Boolean by lazy {
        try {
            val cls = Class.forName(IJK_PLAYER_CLASS)
            val instance = cls.getConstructor().newInstance()
            cls.getMethod("release").invoke(instance)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "IJK so 加载失败，判定为不可用：${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }

    /**
     * [core] / [hardware]：本分支只有一个内核，core 参数保留兼容，hardware 透传给 IJK。
     */
    fun create(context: Context, core: String, hardware: Boolean): PlayerEngine {
        if (!isIjkAvailable()) {
            Log.w(TAG, "当前包内 IJK 不可用（so 被裁或未解压），返回占位引擎")
            return UnavailableEngine()
        }
        return try {
            IjkEngine(context, hardware)
        } catch (t: Throwable) {
            Log.e(TAG, "IJK 初始化失败，返回占位引擎", t)
            UnavailableEngine()
        }
    }
}

/**
 * IJK 不可用时的占位引擎：任何起播都直接回调 onError，绝不崩溃。
 */
private class UnavailableEngine : PlayerEngine {
    override var listener: PlayerEngine.Listener? = null
    override fun start(url: String, hls: Boolean, startMs: Long, speed: Float) {
        listener?.onError(PlayerError.Source("IJK unavailable"))
    }
    override fun play() = Unit
    override fun pause() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun setSpeed(speed: Float) = Unit
    override fun setVolume(volume: Float) = Unit
    override fun attachSurface(holder: Any?) = Unit
    override val positionMs: Long get() = 0L
    override val durationMs: Long get() = 0L
    override val bufferedMs: Long get() = 0L
    override val isPlaying: Boolean get() = false
    override fun release() { listener = null }
}

/**
 * IJK 实现。所有对 IjkMediaPlayer 的调用都可能因 so 缺失抛 UnsatisfiedLinkError，
 * 每个入口都包 try/catch，失败一律转成 onError 回调而不是崩掉播放页。
 */
internal class IjkEngine(
    context: Context,
    private val hardware: Boolean,
) : PlayerEngine {

    private companion object {
        const val TAG = "IjkEngine"

        /** IJK 没有进度回调，自己轮询；500ms 比 300ms UI tick 略慢，把弱 CPU 的唤醒压下来 */
        const val POLL_INTERVAL_MS = 500L
    }

    private val appContext: Context = context.applicationContext

    private var player: IjkMediaPlayer? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    override var listener: PlayerEngine.Listener? = null

    private var released = false

    @Volatile private var cachedPosition = 0L
    @Volatile private var cachedDuration = 0L
    @Volatile private var cachedBuffered = 0L
    @Volatile private var cachedPlaying = false

    private var pendingSpeed = 1f
    private var pendingVolume = 1f
    private var pendingSeek = -1L
    private var autoStart = true

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (released) return
            refreshFromPlayer()
            if (!released) mainHandler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    init {
        val p = IjkMediaPlayer()
        player = p
        configure(p)
        bindListeners(p)
    }

    private fun configure(p: IjkMediaPlayer) {
        // mediacodec=1 硬解，0 走 ffmpeg 自带软解（IJK 相对 Exo 的真正优势）
        p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec", if (hardware) 1L else 0L)
        p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-handle-resolution-change", if (hardware) 1L else 0L)
        p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 1L)
        p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "start-on-prepared", 0L)
        p.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "timeout", 15_000_000L)
        p.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "reconnect", 1L)
        // 让 ffmpeg 在 http 头里带 Range，否则渐进式 MP4 无法 seek
        p.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "http-detect-range-support", 1L)
        p.setScreenOnWhilePlaying(true)
    }

    private fun bindListeners(p: IjkMediaPlayer) {
        p.setOnPreparedListener { mp ->
            if (released) return@setOnPreparedListener
            cachedDuration = mp.duration.coerceAtLeast(0L)
            player?.setSpeed(pendingSpeed)
            mp.setVolume(pendingVolume, pendingVolume)
            if (pendingSeek >= 0L) {
                mp.seekTo(pendingSeek)
                pendingSeek = -1L
            }
            if (autoStart) mp.start() else {
                cachedPlaying = false
                listener?.onPlayingChanged(false)
            }
            listener?.onBufferingChanged(false)
            mainHandler.removeCallbacks(pollRunnable)
            mainHandler.post(pollRunnable)
        }

        p.setOnCompletionListener {
            if (released) return@setOnCompletionListener
            cachedPlaying = false
            mainHandler.removeCallbacks(pollRunnable)
            listener?.onPlayingChanged(false)
            listener?.onEnded()
        }

        p.setOnErrorListener { _, what, extra ->
            if (released) return@setOnErrorListener true
            mainHandler.removeCallbacks(pollRunnable)
            cachedPlaying = false
            listener?.onBufferingChanged(false)
            Log.w(TAG, "IJK 播放失败 what=$what extra=$extra")
            listener?.onError(classifyIjkError(what, extra))
            true
        }

        p.setOnInfoListener { _, what, _ ->
            if (released) return@setOnInfoListener true
            when (what) {
                IMediaPlayer.MEDIA_INFO_BUFFERING_START -> listener?.onBufferingChanged(true)
                IMediaPlayer.MEDIA_INFO_BUFFERING_END -> listener?.onBufferingChanged(false)
                IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START,
                IMediaPlayer.MEDIA_INFO_VIDEO_DECODED_START,
                -> {
                    cachedPlaying = true
                    listener?.onPlayingChanged(true)
                }
            }
            true
        }

        p.setOnVideoSizeChangedListener { _, width, height, _, _ ->
            if (released) return@setOnVideoSizeChangedListener
            if (width > 0 && height > 0) listener?.onVideoSizeChanged(width, height)
        }

        p.setOnBufferingUpdateListener { _, percent ->
            if (released) return@setOnBufferingUpdateListener
            if (percent in 0..100 && cachedDuration > 0L) {
                cachedBuffered = cachedDuration * percent / 100L
            }
        }
    }

    private fun refreshFromPlayer() {
        val p = player ?: return
        if (released) return
        try {
            cachedPosition = p.currentPosition.coerceAtLeast(0L)
            val d = p.duration
            if (d > 0L) cachedDuration = d
            val playing = p.isPlaying
            if (playing != cachedPlaying) {
                cachedPlaying = playing
                listener?.onPlayingChanged(playing)
            }
            val cachedAhead = maxOf(p.videoCachedDuration, p.audioCachedDuration)
            if (cachedAhead > 0L && cachedDuration > 0L) {
                cachedBuffered = (cachedPosition + cachedAhead).coerceAtMost(cachedDuration)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "刷新状态失败：${t.message}")
        }
    }

    override fun start(url: String, hls: Boolean, startMs: Long, speed: Float) {
        if (released) return
        val p = player ?: return
        pendingSpeed = speed
        pendingSeek = if (startMs > 0L) startMs else -1L
        autoStart = true
        try {
            p.setDataSource(appContext, android.net.Uri.parse(url))
            p.prepareAsync()
        } catch (t: Throwable) {
            Log.w(TAG, "IJK 起播失败：${t.javaClass.simpleName}: ${t.message}")
            listener?.onError(PlayerError.Source(t.javaClass.simpleName))
        }
    }

    override fun play() {
        if (released) return
        autoStart = true
        try {
            player?.start()
        } catch (t: Throwable) {
            Log.w(TAG, "play 失败：${t.message}")
        }
    }

    override fun pause() {
        if (released) return
        autoStart = false
        try {
            player?.pause()
            cachedPlaying = false
            listener?.onPlayingChanged(false)
        } catch (t: Throwable) {
            Log.w(TAG, "pause 失败：${t.message}")
        }
    }

    override fun seekTo(positionMs: Long) {
        if (released) return
        val p = player ?: return
        try {
            p.seekTo(positionMs.coerceAtLeast(0L))
        } catch (t: Throwable) {
            Log.w(TAG, "seek 失败：${t.message}")
        }
    }

    override fun setSpeed(speed: Float) {
        if (released) return
        pendingSpeed = speed
        try {
            player?.setSpeed(speed)
        } catch (t: Throwable) {
            Log.w(TAG, "setSpeed 失败：${t.message}")
        }
    }

    override fun setVolume(volume: Float) {
        if (released) return
        pendingVolume = volume.coerceIn(0f, 1f)
        try {
            player?.setVolume(pendingVolume, pendingVolume)
        } catch (t: Throwable) {
            Log.w(TAG, "setVolume 失败：${t.message}")
        }
    }

    override fun attachSurface(holder: Any?) {
        if (released) return
        val surfaceHolder = holder as? SurfaceHolder ?: return
        try {
            player?.setDisplay(surfaceHolder)
        } catch (t: Throwable) {
            Log.w(TAG, "attachSurface 失败：${t.message}")
        }
    }

    override val positionMs: Long get() = if (released) 0L else cachedPosition
    override val durationMs: Long get() = if (released) 0L else cachedDuration
    override val bufferedMs: Long get() = if (released) 0L else cachedBuffered
    override val isPlaying: Boolean get() = !released && cachedPlaying

    override fun release() {
        if (released) return
        released = true
        mainHandler.removeCallbacks(pollRunnable)
        listener = null
        val p = player
        player = null
        try {
            p?.setOnPreparedListener(null)
            p?.setOnCompletionListener(null)
            p?.setOnErrorListener(null)
            p?.setOnInfoListener(null)
            p?.setOnVideoSizeChangedListener(null)
            p?.setOnBufferingUpdateListener(null)
            p?.setDisplay(null)
            p?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "release 异常（已忽略）：${t.message}")
        }
    }
}
