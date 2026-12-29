package app.stickerhub.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Centralized motion system (Spec Section 8.1.F).
 * All durations, easings, springs, and reduced-motion behavior must come from here.
 */
object Motion {
    const val CrossfadeImageMs = 250
    const val TextFadeMs = 200
    const val PageTransitionMs = 250
    const val DeleteDurationMs = 200
    const val ErrorShakeMs = 150
    const val ReducedFadeMs = 90
    const val ToastHoldMs = 1500L

    const val PressScale = 0.96f
    val PageShift = 8.dp

    val StandardEasing: Easing = FastOutSlowInEasing
    val DecelerateEasing: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    fun <T> pressReleaseSpring(reducedMotion: Boolean): SpringSpec<T> =
        if (reducedMotion) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)
        }

    fun <T> selectionPopSpring(reducedMotion: Boolean): SpringSpec<T> =
        if (reducedMotion) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium)
        }

    fun <T> sheetSpring(reducedMotion: Boolean): SpringSpec<T> =
        if (reducedMotion) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
        }

    fun <T> deleteTween(reducedMotion: Boolean): TweenSpec<T> =
        tween(
            durationMillis = if (reducedMotion) ReducedFadeMs else DeleteDurationMs,
            easing = DecelerateEasing
        )

    fun <T> textFadeTween(reducedMotion: Boolean): TweenSpec<T> =
        tween(
            durationMillis = if (reducedMotion) ReducedFadeMs else TextFadeMs,
            easing = StandardEasing
        )

    fun <T> pageTween(reducedMotion: Boolean): TweenSpec<T> =
        tween(
            durationMillis = if (reducedMotion) ReducedFadeMs else PageTransitionMs,
            easing = StandardEasing
        )

    fun isReducedMotionEnabled(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Throwable) {
            false
        }
    }
}

val LocalReducedMotion = compositionLocalOf { false }

@Composable
fun ProvideMotionPreferences(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { Motion.isReducedMotionEnabled(context) }
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        content()
    }
}
