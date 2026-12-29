package app.stickerhub.ui.common

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.stickerhub.domain.AppError
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface UiText {
    data class StringResText(
        @param:StringRes val resId: Int,
        val args: List<Any> = emptyList()
    ) : UiText

    data class PluralResText(
        @param:PluralsRes val resId: Int,
        val count: Int,
        val args: List<Any> = listOf(count)
    ) : UiText

    data class DynamicText(val value: String) : UiText

    @Composable
    fun asString(): String = when (this) {
        is StringResText -> stringResource(resId, *args.toTypedArray())
        is PluralResText -> pluralStringResource(resId, count, *args.toTypedArray())
        is DynamicText -> value
    }

    fun resolve(context: Context): String = when (this) {
        is StringResText -> context.getString(resId, *args.toTypedArray())
        is PluralResText -> context.resources.getQuantityString(resId, count, *args.toTypedArray())
        is DynamicText -> value
    }
}

fun AppError.toUiText(): UiText = when (this) {
    is AppError.RateLimited -> UiText.StringResText(messageRes, listOf(minutesUntilReset()))
    else -> UiText.StringResText(messageRes)
}

object Formatters {
    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.ROOT, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.ROOT, "%.2f GB", gb)
    }

    fun formatTimestamp(epochMillis: Long): String {
        if (epochMillis <= 0L) return "-"
        val formatter = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
        return formatter.format(Date(epochMillis))
    }
}
