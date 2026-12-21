package com.bopbop.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bopbop.app.R

/** Colours from specs/001-bop-bop/design/THIET-KE.md. */
object Pal {
    val Paper = Color(0xFFF2E6C8)
    val Card = Color(0xFFFBF4E0)
    val Ink = Color(0xFF33230F)
    val Green = Color(0xFF2F4A24)
    val Durian = Color(0xFFF2BE3A)
    val DurianDeep = Color(0xFFB98213)
    val Earth = Color(0xFF6B4226)
    val Unripe = Color(0xFF466B2A)
    val Overripe = Color(0xFF8A4B1F)
    val Uncertain = Color(0xFFDCCB9E)
    val BarEmpty = Color(0xFFD3C195)
    val FakeBanner = Color(0xFFB3261E)
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Baloo = FontFamily(
    Font(R.font.baloo2_variable, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
    Font(R.font.baloo2_variable, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

val BeVietnam = FontFamily(
    Font(R.font.bevietnampro_regular, FontWeight.Normal),
    Font(R.font.bevietnampro_semibold, FontWeight.SemiBold),
    Font(R.font.bevietnampro_bold, FontWeight.Bold),
)

object Type {
    val AppName = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 38.sp, color = Pal.Green)
    val ScreenTitle = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, color = Pal.Ink)
    val PrimaryButton = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, color = Pal.Ink)
    val ResultLabel = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 52.sp, color = Pal.Ink)
    val CardTitle = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = Pal.Ink)
    val Body = TextStyle(fontFamily = BeVietnam, fontWeight = FontWeight.Normal, fontSize = 17.sp, color = Pal.Ink)
    val BodyStrong = TextStyle(fontFamily = BeVietnam, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Pal.Ink)
    val Button = TextStyle(fontFamily = BeVietnam, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Pal.Ink)
    val Small = TextStyle(fontFamily = BeVietnam, fontWeight = FontWeight.Normal, fontSize = 14.sp, color = Pal.Ink)
    val Link = TextStyle(fontFamily = BeVietnam, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Pal.Green)
}

@Composable
fun BopBopTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Pal.Green, onPrimary = Pal.Card, background = Pal.Paper, onBackground = Pal.Ink,
            surface = Pal.Card, onSurface = Pal.Ink, secondaryContainer = Pal.Durian, onSecondaryContainer = Pal.Ink,
        ),
        content = content,
    )
}
