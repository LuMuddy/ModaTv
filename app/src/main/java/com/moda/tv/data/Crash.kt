package com.moda.tv.data

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import com.moda.tv.ui.CrashActivity
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 崩溃兜底：把未处理异常的堆栈**直接摆到屏幕上**。
 *
 * 为什么不做远程上报、也不落文件：应用装在客厅电视上，用户既不会接 adb 也不会描述
 * 「点了就退」。远程上报要依赖第三方平台出数（本项目为此踩过整轮坑）；落文件又要把
 * 日志写进 SD 卡根目录，targetSdk 34 下必须申请「所有文件访问」，为了看一眼堆栈
 * 让用户去系统设置里翻开关，代价和收益完全不成比例。屏幕是唯一一定能被看到的地方，
 * 用户拿手机拍一张就能把现场带走。
 *
 * 只在 [com.moda.tv.ModaApp.onCreate] 里调一次，且排在其它初始化前面：
 * 指纹 / 令牌注入本身就可能崩，晚一步接就等于看不见启动期崩溃。
 */
object Crash {

    private const val TAG = "Crash"

    /** 崩溃页所在的进程后缀：主进程已经死了，同进程的 Activity 拉不起来 */
    const val CRASH_PROCESS_SUFFIX = ":crash"

    /**
     * 交给崩溃页的堆栈文本上限。
     *
     * Intent extra 走 Binder，事务缓冲区就 1MB 量级，异常链条不深时堆栈也就几 KB；
     * 真正要防的是递归爆栈那种上百万字符的现场——传过去要么撑爆事务，
     * 要么渲染时把崩溃页自己也拖垮。截到 16K 仍然足够看到「第一帧是谁调的我」。
     */
    private const val MAX_STACK_CHARS = 16_000

    @Volatile
    private var installed = false

    fun install(app: Context) {
        if (installed) return
        installed = true
        val ctx = app.applicationContext
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { startCrashScreen(ctx, thread, error) }
                .onFailure { Log.e(TAG, "崩溃页启动失败", it) }
            // 故意不交给系统的默认处理器：它会弹一个不带任何上下文的「应用已停止运行」。
            // 留半秒让 AMS 把 :crash 进程真正拉起来，然后杀掉自己——
            // 崩溃页跑在另一个进程里，不受这一刀影响。
            runCatching { Thread.sleep(500) }
            Process.killProcess(Process.myPid())
        }
    }

    /** 崩溃页进程：只需要渲染一屏文字，不要读 DataStore、不要算指纹、不要装崩溃处理器 */
    fun isCrashProcess(): Boolean = currentProcessName().endsWith(CRASH_PROCESS_SUFFIX)

    /**
     * 异常 → 屏幕上的堆栈文本。
     *
     * 只产出原始堆栈：这里不带任何中文，界面文案（标题、「已截断」提示）一律由
     * [CrashActivity] 从 string 资源取——数据层不拼上屏文案，这条规矩对崩溃页同样适用。
     */
    private fun stackText(error: Throwable): String =
        StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()

    private fun startCrashScreen(ctx: Context, thread: Thread, error: Throwable) {
        val raw = stackText(error)
        val truncated = raw.length > MAX_STACK_CHARS
        val intent = Intent(ctx, CrashActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
            )
            putExtra(CrashActivity.EXTRA_TITLE, error.javaClass.name)
            putExtra(CrashActivity.EXTRA_MESSAGE, error.message.orEmpty())
            putExtra(CrashActivity.EXTRA_THREAD, thread.name)
            putExtra(CrashActivity.EXTRA_STACK, raw.take(MAX_STACK_CHARS))
            putExtra(CrashActivity.EXTRA_TRUNCATED, truncated)
        }
        ctx.startActivity(intent)
    }

    private fun currentProcessName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return Application.getProcessName()
        // API 28 以下没有公开 API：/proc/self/cmdline 就是当前进程名，末尾带 NUL
        return runCatching { File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n') }
            .getOrDefault("")
    }
}
