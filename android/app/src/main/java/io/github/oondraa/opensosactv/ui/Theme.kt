package io.github.oondraa.opensosactv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oondraa.opensosactv.R

/**
 * Vizuální systém webu (src/ui/styles/app.css) převedený na dp.
 * Web je navržený pro 1920 px s 1rem = 16 px; TV má 960 × 540 dp, takže 1rem = 8 dp.
 */
object C {
    val bg = Color(0xFF050505)
    val raise = Color(0xFF0D0D0F)
    val ink = Color(0xFFF5F5F7)
    val ink2 = Color(0xA3EBEBF5)
    val ink3 = Color(0x61EBEBF5)
    val hair = Color(0x17FFFFFF)
    val hairStrong = Color(0x2EFFFFFF)
    val glass = Color(0x8F1C1C20)
    val glassStrong = Color(0xD1121216)
    val accent = Color(0xFFFF5A36)
    val accentSoft = Color(0x29FF5A36)
    val ok = Color(0xFF30D158)
    val mid = Color(0xFFFFD60A)
    val focus = Color(0xFFF5F5F7)
}

val Geist = FontFamily(
    Font(R.font.geist_400, FontWeight.Normal),
    Font(R.font.geist_500, FontWeight.Medium),
    Font(R.font.geist_600, FontWeight.SemiBold),
    Font(R.font.geist_700, FontWeight.Bold),
    Font(R.font.geist_800, FontWeight.ExtraBold),
)

object T {
    private val base = TextStyle(fontFamily = Geist, color = C.ink)
    val display = base.copy(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp, lineHeight = 42.sp)
    val displaySm = base.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp, lineHeight = 33.sp)
    val title = base.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
    val body = base.copy(fontSize = 13.sp, color = C.ink2, lineHeight = 19.sp)
    val meta = base.copy(fontSize = 12.sp, color = C.ink2, fontWeight = FontWeight.Medium)
    val small = base.copy(fontSize = 10.sp, color = C.ink2, fontWeight = FontWeight.Medium)
    val button = base.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    val card = base.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
}

object D {
    val gutter = 88.dp        // obsah začíná za lištou (= TV safe area)
    val rail = 44.dp
    val posterW = 100.dp
    val posterH = 150.dp
    val wideW = 192.dp
    val wideH = 108.dp
    val rowGap = 10.dp
    val radius = 7.dp
    val radiusLg = 14.dp
}
