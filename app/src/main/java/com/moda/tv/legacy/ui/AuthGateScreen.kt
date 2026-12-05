package com.moda.tv.legacy.ui

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.moda.tv.R
import com.moda.tv.legacy.ui.components.qrBitmap
import com.moda.tv.data.WxPoll
import com.moda.tv.ui.QrPollResult
import com.moda.tv.ui.QrTicketResult
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 二维码原文前缀 = 微信「在微信里确认登录」地址（与 master 的常量一致）。 */
private const val WX_QR_TEXT_PREFIX = "https://open.weixin.qq.com/connect/confirm?uuid="

/**
 * 授权门（View 版）。主路径：进屏自动取码 → 每 1.5s 轮询 → 扫到 need_code 时补授权码。
 * 授权成功靠 sessionState 变化触发 Router 重绘切到正常界面，这里不做任何跳转。
 */
class AuthGateScreen(context: Context, vm: TvViewModel, private val onExit: () -> Unit) : LegacyScreen(context, vm) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var pollJob: Job? = null

    private val qrImage = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        textSize = 18f
        gravity = Gravity.CENTER
        setPadding(0, dp(16), 0, dp(16))
    }
    private val codeInput = EditText(context).apply {
        hint = context.getString(R.string.gate_code_placeholder)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        setSingleLine()
        visibility = View.GONE
    }
    private val codeRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
    }
    private val refreshBtn = button(context.getString(R.string.gate_refresh_qr)) { requestQr() }
    private val activateBtn = button(context.getString(R.string.gate_activate)) { doActivate() }
    private val exitBtn = button(context.getString(R.string.gate_exit)) { onExit() }

    init {
        setBackgroundColor(LegacyColors.bg)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(40), dp(24), dp(40), dp(24))
        }
        column.addView(sectionTitle(context.getString(R.string.gate_title)))
        column.addView(TextView(context).apply {
            text = context.getString(R.string.gate_message)
            setTextColor(LegacyColors.textDim)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(16))
        })
        // 二维码放在纯白底框里：屏幕上必须是干净黑白模块 + 留白，暗色主题不能渗到底
        val qrBox = FrameLayout(context).apply {
            setBackgroundColor(0xFFFFFFFF.toInt())
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        qrBox.addView(qrImage, FrameLayout.LayoutParams(dp(260), dp(260)))
        column.addView(qrBox, LinearLayout.LayoutParams(dp(284), dp(284)))
        column.addView(status)
        codeRow.addView(codeInput, LinearLayout.LayoutParams(dp(280), WRAP))
        codeRow.addView(activateBtn)
        column.addView(codeRow)
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        buttons.addView(refreshBtn)
        buttons.addView(exitBtn)
        column.addView(buttons, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(8) })
        addView(column, LayoutParams(MATCH, MATCH))

        status.text = context.getString(R.string.gate_qr_loading)
        requestQr()
    }

    private fun requestQr() {
        pollJob?.cancel()
        status.text = context.getString(R.string.gate_qr_loading)
        scope.launch {
            when (val r = vm.startQr()) {
                is QrTicketResult.Ok -> {
                    qrImage.setImageBitmap(qrBitmap(WX_QR_TEXT_PREFIX + r.ticket.uuid, dp(260)))
                    status.text = context.getString(R.string.gate_qr_hint)
                    startPolling(r.ticket.sid)
                }
                is QrTicketResult.Failed -> status.text = r.text
            }
        }
    }

    private fun startPolling(sid: String) {
        pollJob = scope.launch {
            while (isActive) {
                delay(1500)
                when (val r = vm.pollQr(sid)) {
                    is QrPollResult.Failed -> status.text = r.text
                    is QrPollResult.Ok -> when (val p = r.poll) {
                        WxPoll.Pending -> status.text = context.getString(R.string.gate_qr_hint)
                        WxPoll.Scanned -> status.text = context.getString(R.string.gate_scanned)
                        WxPoll.Expired -> {
                            status.text = context.getString(R.string.gate_expired)
                            return@launch
                        }
                        is WxPoll.Authorized -> {
                            status.text = context.getString(R.string.gate_title)
                            return@launch
                        }
                        is WxPoll.NeedCode -> {
                            showCodeEntry(p.token)
                            return@launch
                        }
                    }
                }
            }
        }
    }

    private fun showCodeEntry(token: String) {
        status.text = context.getString(R.string.gate_need_code)
        codeRow.visibility = View.VISIBLE
        codeInput.requestFocus()
        codeInput.setOnFocusChangeListener { _, _ -> }
        // token 挂在 view 上，激活时取
        codeRow.tag = token
    }

    private fun doActivate() {
        val token = codeRow.tag as? String ?: return
        val code = codeInput.text.toString()
        scope.launch {
            status.text = context.getString(R.string.gate_activating)
            val err = vm.activate(token, code)
            if (err == null) status.text = context.getString(R.string.gate_title) else status.text = err
        }
    }

    override fun refresh() = Unit

    override fun onDetachedFromWindow() {
        pollJob?.cancel()
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.text)
        textSize = 16f
        setPadding(dp(20), dp(12), dp(20), dp(12))
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(LegacyColors.surface)
        setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8); marginEnd = dp(8) }
    }

    private fun sectionTitle(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(LegacyColors.text)
        textSize = 26f
        gravity = Gravity.CENTER
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
