package com.moda.tv.legacy.ui

import android.content.Context
import com.moda.tv.R
import com.moda.tv.model.AppError
import com.moda.tv.model.PlayerError
import com.moda.tv.model.Tier
import com.moda.tv.model.TierName

/** 错误码 → 文案的唯一出口（View 版）。与 master 的 ui/components/ErrorText.kt 一一对应，不许在别处再拼一份。 */
fun appErrorText(context: Context, error: AppError): String = when (error) {
    is AppError.Http -> context.getString(R.string.err_http, error.code)
    AppError.EmptyPayload -> context.getString(R.string.err_empty_payload)
    AppError.NoVideo -> context.getString(R.string.err_no_video)
    AppError.EmptyPlayUrl -> context.getString(R.string.err_empty_play_url)
    is AppError.Upstream -> context.getString(R.string.err_upstream)
    AppError.Network -> context.getString(R.string.err_network)
    AppError.Unauthorized -> context.getString(R.string.err_unauthorized)
    AppError.AuthFailed -> context.getString(R.string.err_auth_failed)
    AppError.Storage -> context.getString(R.string.err_storage)
    AppError.Unknown -> context.getString(R.string.err_unknown)
}

fun playerErrorText(context: Context, error: PlayerError): String = when (error) {
    is PlayerError.Codec -> context.getString(R.string.err_player_codec)
    is PlayerError.Source -> context.getString(R.string.err_player_src)
    is PlayerError.Unknown -> context.getString(R.string.err_player_unknown)
}

/** 清晰度档位名：上游原文照抄，本地档位取资源（与 master 的 tierNameText 同义）。 */
fun tierText(context: Context, tier: Tier): String = when (val d = tier.display) {
    is TierName.Upstream -> d.text
    is TierName.Local -> context.getString(d.resId)
}
