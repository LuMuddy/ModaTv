package com.moda.tv.ui

import com.moda.tv.model.AppError
import com.moda.tv.model.UpdateInfo
import java.io.File

/**
 * 更新弹窗的状态机与进度快照（4.4 分支）。
 *
 * 这两个类型原本定义在 Compose 版 UpdateDialog.kt 里；4.4 分支删掉了那个文件，
 * 但 TvViewModel（复用）要用它们，所以把**纯类型定义**抽到这里，View 版弹窗后续直接复用。
 * 与 master 的定义保持一致，避免 ViewModel 逻辑分叉。
 */
sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Latest : UpdateUi
    data object Checking : UpdateUi
    data class Available(val info: UpdateInfo) : UpdateUi
    data class Downloading(val info: UpdateInfo) : UpdateUi
    data class Ready(val info: UpdateInfo, val apk: File) : UpdateUi
    data class Failed(val info: UpdateInfo, val error: AppError) : UpdateUi
}

data class UpdateProgress(val downloaded: Long = 0L, val total: Long = 0L) {
    val percent: Int
        get() = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else -1

    val fraction: Float
        get() = if (total > 0L) downloaded.toFloat() / total.toFloat() else 0f
}
