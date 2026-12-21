package com.bopbop.app.debug

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bopbop.app.BopBopApp
import com.bopbop.app.R
import com.bopbop.app.audio.RealSources
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.ui.Pal
import com.bopbop.app.ui.SecondaryButton
import com.bopbop.app.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** DEBUG BUILDS ONLY: which source the next measurement uses. */
enum class DebugMode { MIC, CLEAN, NOISY_TAPS, LOUD_NOISE, QUIET, FAKE_RESULTS }

object DebugSources {
    @Volatile var mode: DebugMode = DebugMode.MIC
    val fake = FakeMeasureSource()

    fun apply(app: BopBopApp, m: DebugMode) {
        mode = m
        app.measureSource = when (m) {
            DebugMode.MIC -> RealSources.microphone(app)
            DebugMode.CLEAN -> RealSources.withInput(app) { SyntheticInput(SyntheticScenario.CLEAN_TAPS) }
            DebugMode.NOISY_TAPS -> RealSources.withInput(app) { SyntheticInput(SyntheticScenario.NOISY_TAPS) }
            DebugMode.LOUD_NOISE -> RealSources.withInput(app) { SyntheticInput(SyntheticScenario.LOUD_NOISE_ONLY) }
            DebugMode.QUIET -> RealSources.withInput(app) { SyntheticInput(SyntheticScenario.QUIET_NO_TAPS) }
            DebugMode.FAKE_RESULTS -> fake
        }
    }
}

private fun chipModifier(on: Boolean, onClick: () -> Unit) = Modifier
    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
    .clip(RoundedCornerShape(14.dp))
    .background(if (on) Pal.Durian else Pal.Card)
    .border(BorderStroke(2.dp, Pal.Earth), RoundedCornerShape(14.dp))
    .selectable(selected = on, role = Role.RadioButton, onClick = onClick)
    .padding(horizontal = 12.dp, vertical = 8.dp)

@Composable
private fun Chip(on: Boolean, label: String, tag: String, onClick: () -> Unit) {
    Box(chipModifier(on, onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Text(label, style = Type.Button.copy(fontSize = 15.sp))
    }
}

/** DEBUG BUILDS ONLY: choose the real microphone, a synthetic signal through the real pipeline, or the old fake results. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugHomePanel(source: MeasureSource, onChanged: () -> Unit) {
    val app = BopBopApp.instance
    var mode by remember { mutableStateOf(if (source is FakeMeasureSource) DebugMode.FAKE_RESULTS else DebugSources.mode) }
    var selected by remember { mutableStateOf(DebugSources.fake.next) }
    val modes = listOf(
        DebugMode.MIC to R.string.debug_mode_mic,
        DebugMode.CLEAN to R.string.debug_mode_clean,
        DebugMode.NOISY_TAPS to R.string.debug_mode_noisy_taps,
        DebugMode.LOUD_NOISE to R.string.debug_mode_loud,
        DebugMode.QUIET to R.string.debug_mode_quiet,
        DebugMode.FAKE_RESULTS to R.string.debug_mode_fake,
    )
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.debug_source_title), style = Type.Small)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { (m, label) ->
                Chip(mode == m, stringResource(label), "debug_mode_${m.name}") {
                    mode = m; DebugSources.apply(app, m); onChanged()
                }
            }
        }
        if (mode == DebugMode.FAKE_RESULTS) {
            val options = listOf<Pair<FakeScenario?, Int>>(
                null to R.string.debug_round_robin,
                FakeScenario.UNRIPE to R.string.result_unripe,
                FakeScenario.RIPE to R.string.result_ripe,
                FakeScenario.OVERRIPE to R.string.result_overripe,
                FakeScenario.UNCERTAIN to R.string.result_uncertain,
                FakeScenario.NOISY to R.string.debug_noisy,
                FakeScenario.TIMEOUT to R.string.debug_timeout,
            )
            Text(stringResource(R.string.debug_panel_title), style = Type.Small)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (scenario, label) ->
                    Chip(selected == scenario, stringResource(label), "debug_fake_${scenario?.name ?: "RR"}") {
                        selected = scenario; DebugSources.fake.next = scenario
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ WAV saving (debug only)
object WavFile {
    /** 16-bit mono PCM WAV from floats in [-1, 1]. */
    fun write(pcm: FloatArray, sampleRate: Int, out: OutputStream) {
        val dataLen = pcm.size * 2
        val bb = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + dataLen).put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(dataLen)
        for (v in pcm) bb.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        out.write(bb.array())
    }

    /** Saves to Download/BopBop (Android 10+) or the app's external files dir. Returns where it went. */
    fun save(context: Context, rec: RecordingHook.Recorded): String {
        val name = "bopbop_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date(rec.timeMillis))}.wav"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/BopBop")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("cannot create file")
            context.contentResolver.openOutputStream(uri)!!.use { write(rec.pcm, rec.sampleRate, it) }
            return "Download/BopBop/$name"
        }
        val dir = File(context.getExternalFilesDir(null), "recordings").apply { mkdirs() }
        File(dir, name).outputStream().use { write(rec.pcm, rec.sampleRate, it) }
        return File(dir, name).absolutePath
    }
}

/** DEBUG BUILDS ONLY: "save the last recording as WAV" button on result screens. */
@Composable
fun DebugResultActions() {
    val rec = RecordingHook.last ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val okFmt = stringResource(R.string.debug_wav_saved)
    val failFmt = stringResource(R.string.debug_wav_failed)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SecondaryButton(stringResource(R.string.debug_save_wav), {
            scope.launch {
                message = try {
                    okFmt.format(withContext(Dispatchers.IO) { WavFile.save(ctx, rec) })
                } catch (e: Exception) {
                    failFmt.format(e.message ?: "")
                }
            }
        }, Modifier.fillMaxWidth().testTag("btn_save_wav"))
        message?.let { Text(it, style = Type.Small, modifier = Modifier.testTag("wav_message")) }
        Text(rec.info, style = Type.Small)
    }
}
