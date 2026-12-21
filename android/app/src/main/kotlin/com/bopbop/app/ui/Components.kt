package com.bopbop.app.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bopbop.app.R
import com.bopbop.app.domain.Confidence
import com.bopbop.app.domain.RipenessKind

/** True when the user turned animations off (Settings > Accessibility > Remove animations). */
@Composable
fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** Largest height for Chú Tư; shrinks first when text is enlarged (design: "thu nhỏ chú Tư trước"). */
@Composable
fun chuTuMaxHeight(normal: Dp = 240.dp): Dp {
    val scale = LocalDensity.current.fontScale
    return when {
        scale >= 1.6f -> 90.dp
        scale >= 1.25f -> normal * 0.6f
        else -> normal
    }
}

@Composable
fun ChuTu(resId: Int, modifier: Modifier = Modifier, bounceKey: Int = 0, maxHeight: Dp = chuTuMaxHeight()) {
    val still = reducedMotion()
    val anim = remember { Animatable(1f) }
    LaunchedEffect(bounceKey) {
        if (!still && bounceKey > 0) {
            anim.animateTo(1.06f, tween(70))
            anim.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    Image(
        painter = painterResource(resId),
        contentDescription = null, // decorative: the words next to it carry the meaning (FR-05)
        contentScale = ContentScale.Fit,
        modifier = modifier
            .heightIn(max = maxHeight)
            .graphicsLayer {
                scaleX = anim.value
                scaleY = anim.value
                transformOrigin = TransformOrigin(0.5f, 1f)
            },
    )
}

@Composable
fun SpeechBubble(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Pal.Card)
            .border(BorderStroke(2.dp, Pal.Earth), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.BodyStrong, textAlign = TextAlign.Center)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val top = if (enabled) Pal.Durian else Pal.BarEmpty
    val deep = if (enabled) Pal.DurianDeep else Pal.Uncertain
    // The whole control (shadow + face) is ONE clickable node, so enabled/disabled is reported to TalkBack correctly.
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 77.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 72.dp).offset(y = 5.dp).background(deep, RoundedCornerShape(22.dp)))
        Box(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(top)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = Type.PrimaryButton, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Pal.Card)
            .border(BorderStroke(2.5.dp, Pal.Earth), RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.Button, textAlign = TextAlign.Center)
    }
}

/** 48 dp square button with a drawn icon (design: top bar buttons). */
@Composable
fun IconTile(description: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: @Composable () -> Unit) {
    Box(
        modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Pal.Card)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { icon() }
}

@Composable
fun BackIcon() = Canvas(Modifier.size(22.dp)) {
    val s = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Pal.Ink, Offset(size.width * 0.65f, size.height * 0.1f), Offset(size.width * 0.3f, size.height * 0.5f), s.width, StrokeCap.Round)
    drawLine(Pal.Ink, Offset(size.width * 0.3f, size.height * 0.5f), Offset(size.width * 0.65f, size.height * 0.9f), s.width, StrokeCap.Round)
}

@Composable
fun ClockIcon() = Canvas(Modifier.size(24.dp)) {
    val w = 2.5.dp.toPx()
    drawCircle(Pal.Ink, radius = size.minDimension / 2 - w, style = Stroke(w))
    drawLine(Pal.Ink, center, Offset(center.x, size.height * 0.22f), w, StrokeCap.Round)
    drawLine(Pal.Ink, center, Offset(size.width * 0.72f, center.y), w, StrokeCap.Round)
}

@Composable
fun SlidersIcon() = Canvas(Modifier.size(24.dp)) {
    val w = 2.5.dp.toPx()
    val r = 3.5.dp.toPx()
    drawLine(Pal.Ink, Offset(0f, size.height * 0.3f), Offset(size.width, size.height * 0.3f), w, StrokeCap.Round)
    drawLine(Pal.Ink, Offset(0f, size.height * 0.7f), Offset(size.width, size.height * 0.7f), w, StrokeCap.Round)
    drawCircle(Pal.Card, r + w, Offset(size.width * 0.7f, size.height * 0.3f))
    drawCircle(Pal.Ink, r, Offset(size.width * 0.7f, size.height * 0.3f), style = Stroke(w))
    drawCircle(Pal.Card, r + w, Offset(size.width * 0.3f, size.height * 0.7f))
    drawCircle(Pal.Ink, r, Offset(size.width * 0.3f, size.height * 0.7f), style = Stroke(w))
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(stringResource(R.string.back), onBack) { BackIcon() }
        Spacer(Modifier.width(14.dp))
        Text(title, style = Type.ScreenTitle, modifier = Modifier.semantics { heading() })
    }
}

fun kindColors(kind: RipenessKind): Pair<Color, Color> = when (kind) {
    RipenessKind.UNRIPE -> Pal.Unripe to Color.White
    RipenessKind.RIPE -> Pal.Durian to Pal.Ink
    RipenessKind.OVERRIPE -> Pal.Overripe to Color.White
}

@Composable
fun kindLabel(kind: RipenessKind): String = stringResource(
    when (kind) {
        RipenessKind.UNRIPE -> R.string.result_unripe
        RipenessKind.RIPE -> R.string.result_ripe
        RipenessKind.OVERRIPE -> R.string.result_overripe
    },
)

@Composable
fun confidenceLabel(c: Confidence): String = stringResource(if (c == Confidence.HIGH) R.string.confidence_high else R.string.confidence_medium)

/** Three dashes: 3 filled = Cao, 2 filled = Vừa. Decorative; the word carries the meaning. */
@Composable
fun ConfidenceBars(c: Confidence) {
    val filled = if (c == Confidence.HIGH) 3 else 2
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.clearAndSetSemantics { }) {
        repeat(3) { i ->
            Box(Modifier.size(width = 30.dp, height = 12.dp).clip(RoundedCornerShape(6.dp)).background(if (i < filled) Pal.Green else Pal.BarEmpty))
        }
    }
}

/** Numbered circle: filled = tap heard, dashed = still to come. */
@Composable
fun TapDot(index: Int, heard: Boolean, description: String) {
    Box(
        Modifier.size(48.dp).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (heard) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(Pal.Durian))
        } else {
            Canvas(Modifier.size(44.dp)) {
                drawCircle(Pal.DurianDeep, radius = size.minDimension / 2 - 1.5.dp.toPx(), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            }
        }
        Text(index.toString(), style = Type.BodyStrong.copy(fontSize = 18.sp), modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
fun FakeBanner() {
    val d = stringResource(R.string.fake_banner_desc)
    Box(
        Modifier.fillMaxWidth().background(Pal.FakeBanner).padding(vertical = 4.dp).semantics { contentDescription = d },
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.fake_banner), style = Type.Button.copy(color = Color.White), modifier = Modifier.clearAndSetSemantics { })
    }
}
