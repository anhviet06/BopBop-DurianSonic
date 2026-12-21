package com.bopbop.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bopbop.app.R
import com.bopbop.app.debug.DebugHomePanel
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.Confidence
import com.bopbop.app.domain.DEFAULT_TARGET_TAPS
import com.bopbop.app.domain.Feedback
import com.bopbop.app.domain.HistoryEntry
import com.bopbop.app.domain.ListenFailure
import com.bopbop.app.domain.RipenessKind
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val EdgePadding = 22.dp

@Composable
private fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = EdgePadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { content(); Spacer(Modifier.height(16.dp)) }
}

// ---------------------------------------------------------------- Trang chính
@Composable
fun HomeScreen(
    availability: Availability,
    onStart: () -> Unit,
    onGuide: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    debugPanel: @Composable () -> Unit,
) {
    ScreenColumn(Modifier.testTag("screen_home")) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.home_title), style = Type.AppName,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            IconTile(stringResource(R.string.home_history_button), onHistory, Modifier.testTag("btn_history")) { ClockIcon() }
            Spacer(Modifier.width(10.dp))
            IconTile(stringResource(R.string.home_settings_button), onSettings, Modifier.testTag("btn_settings")) { SlidersIcon() }
        }
        Spacer(Modifier.height(8.dp))
        SpeechBubble(stringResource(R.string.home_bubble))
        ChuTu(R.drawable.chu_tu_trang_chinh, Modifier.align(Alignment.CenterHorizontally))
        if (availability == Availability.NO_MODEL) {
            InfoCard(stringResource(R.string.home_no_model_title), stringResource(R.string.home_no_model_body), Modifier.testTag("no_model_card"))
        }
        PrimaryButton(
            stringResource(R.string.home_start), onStart,
            Modifier.testTag("btn_start"), enabled = availability == Availability.AVAILABLE,
        )
        Text(
            stringResource(R.string.home_how_to),
            style = Type.Link.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .defaultMinSize(minHeight = 48.dp)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onGuide)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("btn_guide"),
        )
        debugPanel()
    }
}

@Composable
private fun InfoCard(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = Type.CardTitle)
        Text(body, style = Type.Body)
    }
}

// ---------------------------------------------------------------- Hướng dẫn gõ
@Composable
fun GuideScreen(onBack: () -> Unit) {
    ScreenColumn(Modifier.testTag("screen_guide")) {
        TopBar(stringResource(R.string.guide_title), onBack)
        ChuTu(R.drawable.chu_tu_trang_chinh, Modifier.align(Alignment.CenterHorizontally), maxHeight = chuTuMaxHeight(170.dp))
        val steps = listOf(
            stringResource(R.string.guide_step1),
            stringResource(R.string.guide_step2),
            stringResource(R.string.guide_step3, DEFAULT_TARGET_TAPS),
        )
        steps.forEachIndexed { i, text ->
            val label = stringResource(R.string.guide_step_number, i + 1)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.Card).padding(14.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "$label. $text" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(50)).background(Pal.Durian), contentAlignment = Alignment.Center) {
                    Text((i + 1).toString(), style = Type.CardTitle)
                }
                Text(text, style = Type.Body, modifier = Modifier.weight(1f))
            }
        }
        PrimaryButton(stringResource(R.string.guide_done), onBack, Modifier.testTag("btn_guide_done"))
    }
}

// ---------------------------------------------------------------- Đang nghe
@Composable
fun ListeningScreen(heard: Int, target: Int, analyzing: Boolean, onCancel: () -> Unit) {
    ScreenColumn(Modifier.testTag("screen_listening")) {
        TopBar(stringResource(R.string.listening_title), onCancel)
        SpeechBubble(stringResource(R.string.listening_bubble))
        ChuTu(R.drawable.chu_tu_dang_nghe, Modifier.align(Alignment.CenterHorizontally), bounceKey = heard)
        val count = stringResource(R.string.listening_count, heard, target)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Pal.Card).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (analyzing) stringResource(R.string.listening_analyzing) else count,
                style = Type.CardTitle, textAlign = TextAlign.Center,
                modifier = Modifier.testTag("listening_count").semantics { liveRegion = LiveRegionMode.Polite },
            )
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 1..target) {
                    val done = i <= heard
                    TapDot(
                        i, done,
                        stringResource(if (done) R.string.listening_tap_done else R.string.listening_tap_pending, i),
                    )
                }
            }
            Text(stringResource(R.string.listening_hint, target), style = Type.Small, textAlign = TextAlign.Center)
        }
        SecondaryButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth().testTag("btn_cancel"))
    }
}

// ---------------------------------------------------------------- Kết quả
private fun chuTuFor(kind: RipenessKind) = when (kind) {
    RipenessKind.UNRIPE -> R.drawable.chu_tu_chua_chin
    RipenessKind.RIPE -> R.drawable.chu_tu_chin
    RipenessKind.OVERRIPE -> R.drawable.chu_tu_chin_qua
}

@Composable
private fun adviceFor(kind: RipenessKind) = stringResource(
    when (kind) {
        RipenessKind.UNRIPE -> R.string.advice_unripe
        RipenessKind.RIPE -> R.string.advice_ripe
        RipenessKind.OVERRIPE -> R.string.advice_overripe
    },
)

@Composable
private fun ResultTag(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 80.dp).clip(RoundedCornerShape(22.dp)).background(bg).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.ResultLabel.copy(color = fg), textAlign = TextAlign.Center) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultScreen(
    entry: HistoryEntry?,
    uncertain: Boolean,
    failure: ListenFailure?,
    onBack: () -> Unit,
    onFeedback: (Feedback) -> Unit,
    onAgain: () -> Unit,
) {
    ScreenColumn(Modifier.testTag("screen_result")) {
        TopBar(stringResource(R.string.result_title), onBack)
        when {
            entry != null -> {
                val label = kindLabel(entry.kind)
                val conf = confidenceLabel(entry.confidence)
                val advice = adviceFor(entry.kind)
                val summary = stringResource(R.string.result_summary, label, conf, advice)
                val (bg, fg) = kindColors(entry.kind)
                Column(
                    Modifier.semantics(mergeDescendants = true) { contentDescription = summary; liveRegion = LiveRegionMode.Polite }.testTag("result_ripeness_${entry.kind.name}"),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ChuTu(chuTuFor(entry.kind), Modifier.align(Alignment.CenterHorizontally))
                    ResultTag(label, bg, fg)
                    // FlowRow: at 200% text the bars wrap under the words instead of running off the screen
                    FlowRow(
                        Modifier.align(Alignment.CenterHorizontally),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.confidence_label, conf), style = Type.BodyStrong)
                        ConfidenceBars(entry.confidence)
                    }
                    SpeechBubble(advice)
                }
                FeedbackBlock(entry.feedback, onFeedback)
                PrimaryButton(stringResource(R.string.result_again_other), onAgain, Modifier.testTag("btn_again"))
            }
            uncertain -> {
                val advice = stringResource(R.string.advice_uncertain)
                val hint = stringResource(R.string.result_uncertain_hint)
                val summary = stringResource(R.string.result_summary_uncertain, "$hint $advice")
                Column(
                    Modifier.semantics(mergeDescendants = true) { contentDescription = summary; liveRegion = LiveRegionMode.Polite }.testTag("result_uncertain"),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ChuTu(R.drawable.chu_tu_chua_chac, Modifier.align(Alignment.CenterHorizontally))
                    ResultTag(stringResource(R.string.result_uncertain), Pal.Uncertain, Pal.Ink)
                    Text(hint, style = Type.BodyStrong, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    SpeechBubble(advice)
                }
                PrimaryButton(stringResource(R.string.result_again_retry), onAgain, Modifier.testTag("btn_again"))
            }
            failure != null -> {
                val (title, body) = when (failure) {
                    ListenFailure.NO_MODEL -> R.string.failure_no_model_title to R.string.failure_no_model_body
                    ListenFailure.TOO_NOISY -> R.string.failure_noisy_title to R.string.failure_noisy_body
                    ListenFailure.TIMEOUT -> R.string.failure_timeout_title to R.string.failure_timeout_body
                }
                val t = stringResource(title)
                val b = stringResource(body)
                Column(
                    Modifier.semantics(mergeDescendants = true) { contentDescription = "$t. $b"; liveRegion = LiveRegionMode.Polite }.testTag("result_failure_${failure.name}"),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ChuTu(R.drawable.chu_tu_chua_chac, Modifier.align(Alignment.CenterHorizontally))
                    ResultTag(t, Pal.Uncertain, Pal.Ink)
                    SpeechBubble(b)
                }
                if (failure != ListenFailure.NO_MODEL) {
                    PrimaryButton(stringResource(R.string.result_again_retry), onAgain, Modifier.testTag("btn_again"))
                }
            }
        }
        Text(stringResource(R.string.estimate_note), style = Type.Small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun FeedbackBlock(current: Feedback?, onFeedback: (Feedback) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.feedback_question), style = Type.BodyStrong, textAlign = TextAlign.Center)
        if (current != null) {
            Text(
                stringResource(if (current == Feedback.CORRECT) R.string.feedback_reported_correct else R.string.feedback_reported_wrong),
                style = Type.Button, modifier = Modifier.testTag("feedback_reported"),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(stringResource(R.string.feedback_correct), { onFeedback(Feedback.CORRECT) }, Modifier.weight(1f).testTag("btn_correct"))
            SecondaryButton(stringResource(R.string.feedback_wrong), { onFeedback(Feedback.WRONG) }, Modifier.weight(1f).testTag("btn_wrong"))
        }
    }
}

// ---------------------------------------------------------------- Lịch sử
@Composable
private fun formatTime(millis: Long): String {
    val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        sameDay(now, then) -> stringResource(R.string.history_today, hm)
        sameDay(yesterday, then) -> stringResource(R.string.history_yesterday, hm)
        else -> SimpleDateFormat("dd/MM, HH:mm", Locale.getDefault()).format(Date(millis))
    }
}

@Composable
fun HistoryScreen(history: List<HistoryEntry>, onBack: () -> Unit, onFeedback: (Long, Feedback) -> Unit, onClear: () -> Unit) {
    var editing by remember { mutableStateOf<Long?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    ScreenColumn(Modifier.testTag("screen_history")) {
        TopBar(stringResource(R.string.history_title), onBack)
        Text(stringResource(R.string.history_hint), style = Type.Body)
        if (history.isEmpty()) {
            Text(stringResource(R.string.history_empty), style = Type.BodyStrong, modifier = Modifier.testTag("history_empty"))
        }
        history.forEach { e ->
            val (bg, fg) = kindColors(e.kind)
            val label = kindLabel(e.kind)
            val time = formatTime(e.timeMillis)
            val conf = stringResource(R.string.history_confidence, confidenceLabel(e.confidence))
            val fb = stringResource(
                when (e.feedback) {
                    null -> R.string.feedback_not_reported
                    Feedback.CORRECT -> R.string.feedback_reported_correct
                    Feedback.WRONG -> R.string.feedback_reported_wrong
                },
            )
            val desc = stringResource(R.string.history_item_desc, label, time, conf, fb)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Pal.Card)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { editing = e.id }
                    .padding(16.dp)
                    .semantics(mergeDescendants = true) { contentDescription = desc }
                    .testTag("history_item"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Text(label, style = Type.CardTitle.copy(color = fg, fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp)))
                    }
                    Text(time, style = Type.Small, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false).padding(start = 8.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(conf, style = Type.Small, modifier = Modifier.weight(1f))
                    Text(fb, style = Type.Small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), textAlign = TextAlign.End)
                }
            }
        }
        if (history.isNotEmpty()) {
            SecondaryButton(stringResource(R.string.history_clear_all), { confirmClear = true }, Modifier.fillMaxWidth().testTag("btn_clear_history"))
        }
    }
    editing?.let { id ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.feedback_question), style = Type.CardTitle) },
            confirmButton = {
                TextButton(onClick = { onFeedback(id, Feedback.CORRECT); editing = null }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text(stringResource(R.string.feedback_correct), style = Type.Button)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { onFeedback(id, Feedback.WRONG); editing = null }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(stringResource(R.string.feedback_wrong), style = Type.Button)
                    }
                    TextButton(onClick = { editing = null }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(stringResource(R.string.close), style = Type.Button)
                    }
                }
            },
            containerColor = Pal.Card,
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.history_clear_confirm_title), style = Type.CardTitle) },
            text = { Text(stringResource(R.string.history_clear_confirm_body), style = Type.Body) },
            confirmButton = {
                TextButton(onClick = { onClear(); confirmClear = false }, modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("btn_clear_confirm")) {
                    Text(stringResource(R.string.history_clear_confirm_yes), style = Type.Button)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text(stringResource(R.string.cancel), style = Type.Button)
                }
            },
            containerColor = Pal.Card,
        )
    }
}

// ---------------------------------------------------------------- Cài đặt
@Composable
fun SettingsScreen(versionName: String, onBack: () -> Unit) {
    ScreenColumn(Modifier.testTag("screen_settings")) {
        TopBar(stringResource(R.string.settings_title), onBack)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Pal.Card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.settings_language), style = Type.CardTitle)
            Text(stringResource(R.string.settings_language_vi), style = Type.Body)
            Text(stringResource(R.string.settings_language_note), style = Type.Small)
        }
        InfoCard(stringResource(R.string.settings_limits_title), stringResource(R.string.settings_limits_body))
        Text(stringResource(R.string.settings_version, versionName), style = Type.Small)
        ChuTu(R.drawable.chu_tu_trang_chinh, Modifier.align(Alignment.CenterHorizontally), maxHeight = chuTuMaxHeight(200.dp))
    }
}
