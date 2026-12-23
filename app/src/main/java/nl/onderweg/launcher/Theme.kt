package nl.onderweg.launcher

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/** Kleuren uit het ontwerp: marineblauw met koperoranje. */
object C {
    val Bg = Color(0xFF0A1220)
    val Card = Color(0xFF111C2E)
    val Line = Color(0xFF1D2B42)
    val Orange = Color(0xFFE0A86E)
    val Light = Color(0xFFEFE3CC)
    val Text = Color(0xFFF3EEE4)
    val Label = Color(0xFFDDE3EC)
    val Muted = Color(0xFFA6B2C6)
    val Warn = Color(0xFFFF5F4A)
}

/**
 * Het ontwerp is gemaakt voor de helft van een 1280×720-scherm (637×684).
 * Alles schaalt mee, zodat het ook klopt als de radio een andere pixeldichtheid gebruikt.
 */
val LocalScale = staticCompositionLocalOf { 1f }

@Composable
fun d(v: Number): Dp = (v.toFloat() * LocalScale.current).dp

@Composable
fun t(v: Number): TextUnit = with(LocalDensity.current) { (v.toFloat() * LocalScale.current).dp.toSp() }

@Composable
fun Scaled(designW: Float = 637f, designH: Float = 684f, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val s = minOf(maxWidth.value / designW, maxHeight.value / designH).coerceIn(0.5f, 1.6f)
        CompositionLocalProvider(LocalScale provides s) { content() }
    }
}
