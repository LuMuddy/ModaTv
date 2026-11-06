package com.moda.tv.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Process
import android.util.TypedValue
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.moda.tv.MainActivity
import com.moda.tv.R

/**
 * 崩溃页。跑在 :crash 进程里（见 AndroidManifest 与 data/Crash.kt）——
 * 主进程崩溃后必须被杀掉，同进程的 Activity 拉不起来，所以这一屏必须在另一个进程里渲染。
 *
 * 为什么这一页不用 Compose：崩溃现场不该再依赖 Compose 的焦点系统与首帧调度，
 * 那套东西一旦在这里出岔子，用户在电视上看到的就是一块死画面——而这一页恰恰是
 * 「其它东西全坏了」时才被拉起来的。原生 ScrollView 自带 D-Pad 上下滚动，
 * 长堆栈翻页不用写一行滚动代码。
 *
 * 屏幕上展示的就是原始堆栈（[EXTRA_STACK]），不落文件、不申请任何存储权限：
 * 用户拿手机拍一张就是完整现场。
 */
class CrashActivity : Activity() {

    private lateinit var stackScroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val message = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
        val thread = intent.getStringExtra(EXTRA_THREAD).orEmpty()
        val stack = intent.getStringExtra(EXTRA_STACK).orEmpty()
        val truncated = intent.getBooleanExtra(EXTRA_TRUNCATED, false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BG)
            setPadding(dp(48), dp(32), dp(48), dp(32))
        }

        root.addView(
            text(getString(R.string.crash_title), 30f, COLOR_DANGER).apply {
                setTypeface(typeface, Typeface.BOLD)
            },
        )
        if (title.isNotBlank()) root.addView(topGap(text(title, 22f, COLOR_TEXT), 18))
        if (message.isNotBlank()) root.addView(topGap(text(message, 18f, COLOR_DIM), 8))
        if (thread.isNotBlank()) {
            root.addView(topGap(text(getString(R.string.crash_thread, thread), 14f, COLOR_DIM), 8))
        }

        root.addView(topGap(text(getString(R.string.crash_stack_label), 14f, COLOR_DIM), 20))
        if (truncated) {
            root.addView(
                topGap(text(getString(R.string.crash_stack_truncated), 14f, COLOR_DANGER), 4),
            )
        }

        // 等宽字体：堆栈本来就是对齐着读的，比例字体下帧号与类名对不齐
        val stackView = text(stack, 12f, COLOR_TEXT).apply {
            typeface = Typeface.MONOSPACE
        }
        stackScroll = ScrollView(this).apply {
            // 必须自己可聚焦：这一页没有任何可聚焦控件，不抢焦点就没人接 D-Pad，
            // 长堆栈根本翻不动
            isFocusable = true
            isFocusableInTouchMode = true
            addView(
                stackView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        root.addView(
            stackScroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(8)
            },
        )
        root.addView(topGap(text(getString(R.string.crash_hint), 14f, COLOR_DIM), 16))

        setContentView(root)
        stackScroll.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            relaunch(); true
        }
        KeyEvent.KEYCODE_BACK -> {
            quit(); true
        }
        // 上下键显式接管：ScrollView 自己那一套靠"它抢到焦点并且内容超长"，
        // 实测在 API 35 的模拟器上没抢到（TextView 的 selectable 会横插一脚），
        // 按键直接漏到 Activity。翻堆栈是这一页唯一的交互，不能靠焦点系统的偶然性。
        KeyEvent.KEYCODE_DPAD_DOWN -> {
            stackScroll.smoothScrollBy(0, dp(80)); true
        }
        KeyEvent.KEYCODE_DPAD_UP -> {
            stackScroll.smoothScrollBy(0, -dp(80)); true
        }
        else -> super.onKeyDown(keyCode, event)
    }

    /** 「确定」= 重新打开应用：:crash 是独立进程，起主界面与结束自己互不影响 */
    private fun relaunch() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
            ),
        )
        quit()
    }

    private fun quit() {
        finishAffinity()
        Process.killProcess(Process.myPid())
    }

    private fun text(value: String, sizeSp: Float, color: Int): TextView = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        // 长类名 / 长 message 一律折行：电视上没有横向滚动，撑出去就是看不到
        setLineSpacing(dp(4).toFloat(), 1f)
    }

    /** 没有布局文件，间距只能手写；给「谁跟谁贴在一起」留一个统一的口子 */
    private fun topGap(view: TextView, gapDp: Int): TextView {
        view.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(gapDp) }
        return view
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        // 与 ui/theme/ModaColors 同值。这一页不走 Compose，颜色只能照抄；
        // 改主题色时这里要跟着改（崩溃页一年也未必打开一次，不值得为它引一层映射）
        private val COLOR_BG = Color.parseColor("#0B0B0F")
        private val COLOR_TEXT = Color.parseColor("#F2F3F7")
        private val COLOR_DIM = Color.parseColor("#9AA0AE")
        private val COLOR_DANGER = Color.parseColor("#FF6B6B")

        const val EXTRA_TITLE = "crash.title"
        const val EXTRA_MESSAGE = "crash.message"
        const val EXTRA_THREAD = "crash.thread"
        const val EXTRA_STACK = "crash.stack"
        const val EXTRA_TRUNCATED = "crash.truncated"
    }
}
