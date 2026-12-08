package io.github.oondraa.opensosactv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val SPRING = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val POP = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
private val DRAW = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
private val GRADIENT = listOf(Color(0xFFFFB347), Color(0xFFFF5A36), Color(0xFFE0245E))

/** Úvodní obrazovka jako na webu: kroužek se dokreslí, naskočí play, nápis, pruh a podpis. */
@Composable
fun Splash() {
    val ring = remember { Animatable(0f) }
    val play = remember { Animatable(0f) }
    val word = remember { Animatable(0f) }
    val rest = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { ring.animateTo(1f, tween(1100, 120, DRAW)) }
        launch { play.animateTo(1f, tween(700, 650, POP)) }
        launch { word.animateTo(1f, tween(800, 750, SPRING)) }
        launch { rest.animateTo(1f, tween(600, 1100, LinearEasing)) }
    }
    val bar by rememberInfiniteTransition(label = "bar").animateFloat(
        -0.4f, 1.0f, infiniteRepeatable(tween(1200, easing = DRAW), RepeatMode.Restart), label = "slide",
    )

    Box(
        Modifier.fillMaxSize().background(C.bg)
            .background(Brush.radialGradient(listOf(Color(0x24FF5A36), Color.Transparent), radius = 900f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(84.dp)) {
                val u = size.minDimension / 64f
                drawArc(
                    Brush.linearGradient(GRADIENT, Offset.Zero, Offset(size.width, size.height)),
                    startAngle = -50f, sweepAngle = 305f * ring.value, useCenter = false,
                    topLeft = Offset(10 * u, 10 * u), size = Size(44 * u, 44 * u), style = Stroke(7 * u, cap = StrokeCap.Round),
                )
                val p = play.value
                if (p > 0f) scale(p.coerceAtLeast(0.01f), Offset(34 * u, 32 * u)) {
                    val tri = Path().apply { moveTo(27.5f * u, 22.75f * u); lineTo(41.25f * u, 32 * u); lineTo(27.5f * u, 41.25f * u); close() }
                    drawPath(tri, Color.White, alpha = p.coerceIn(0f, 1f))
                    drawPath(tri, Color.White, alpha = p.coerceIn(0f, 1f), style = Stroke(2.75f * u, join = StrokeJoin.Round))
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.graphicsLayer { alpha = word.value; translationY = (1 - word.value) * 24f },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Txt("Open", T.displaySm.copy(fontWeight = FontWeight.Normal, fontSize = 26.sp), color = C.ink2)
                Txt("Sosac", T.displaySm.copy(fontWeight = FontWeight.Bold, fontSize = 26.sp))
                Box(Modifier.padding(start = 4.dp).clip(RoundedCornerShape(5.dp)).background(Brush.linearGradient(GRADIENT)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Txt("TV", T.small.copy(fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = 0.8.sp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(Modifier.graphicsLayer { alpha = rest.value }.width(110.dp).height(2.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x14FFFFFF))) {
                Box(
                    Modifier.fillMaxHeight().width(44.dp)
                        .graphicsLayer { translationX = bar * 110.dp.toPx() }
                        .background(Brush.horizontalGradient(GRADIENT)),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.graphicsLayer { alpha = rest.value }) {
                Txt("by ", T.small.copy(color = Color(0x6BEBEBF5), letterSpacing = 0.4.sp))
                Txt("oondraa", T.small.copy(color = Color(0xB8EBEBF5), fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp))
            }
        }
    }
}
