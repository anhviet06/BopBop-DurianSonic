package com.bopbop.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.bopbop.app.domain.ListenFailure

/**
 * Raw microphone via AudioRecord (mono, 16-bit PCM, at a rate the device supports; the Rust core resamples to 22,050 Hz).
 * Source: UNPROCESSED when the device says it supports it, else VOICE_RECOGNITION. AGC / noise suppression / echo
 * cancellation are switched off whenever the device allows it. What really happened is in [info].
 */
class MicInput(context: Context) : PcmInput {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val record: AudioRecord
    private val effects = ArrayList<android.media.audiofx.AudioEffect>()
    private var focusRequest: AudioFocusRequest? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private val shorts: ShortArray

    @Volatile
    override var interruption: ListenFailure? = null
        private set
    override val info: RecordingInfo

    init {
        val unprocessed = Build.VERSION.SDK_INT >= 24 &&
            audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val sources = buildList {
            if (unprocessed) add(MediaRecorder.AudioSource.UNPROCESSED to "UNPROCESSED")
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION")
        }
        var created: AudioRecord? = null
        var usedName = ""
        var usedRate = 0
        loop@ for ((src, name) in sources) {
            for (rate in intArrayOf(48_000, 44_100, 32_000, 22_050, 16_000)) {
                val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (min <= 0) continue
                val r = try {
                    @Suppress("MissingPermission")
                    AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 4)
                } catch (e: Exception) {
                    null
                }
                if (r != null && r.state == AudioRecord.STATE_INITIALIZED) {
                    created = r; usedName = name; usedRate = rate
                    break@loop
                }
                r?.release()
            }
        }
        record = created ?: throw MicUnavailableException("no usable AudioRecord configuration")
        shorts = ShortArray(usedRate / 10)

        val session = record.audioSessionId
        fun <T : android.media.audiofx.AudioEffect> off(available: Boolean, create: () -> T?): Boolean? {
            if (!available) return null
            val e = create() ?: return null
            effects.add(e)
            return try { e.enabled = false; !e.enabled } catch (_: Exception) { false }
        }
        info = RecordingInfo(
            source = usedName,
            sampleRate = usedRate,
            agcDisabled = off(AutomaticGainControl.isAvailable()) { AutomaticGainControl.create(session) },
            noiseSuppressorDisabled = off(NoiseSuppressor.isAvailable()) { NoiseSuppressor.create(session) },
            echoCancelerDisabled = off(AcousticEchoCanceler.isAvailable()) { AcousticEchoCanceler.create(session) },
        )

        // Phone call / other app taking audio: focus loss and (Android 10+) "client silenced".
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    interruption = ListenFailure.INTERRUPTED
                }
            }
            .build()
        focusRequest = focus
        audioManager.requestAudioFocus(focus)
        if (Build.VERSION.SDK_INT >= 29) {
            val cb = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                    val mine = configs.firstOrNull { it.clientAudioSessionId == session }
                    if (mine != null && mine.isClientSilenced) interruption = ListenFailure.INTERRUPTED
                }
            }
            recordingCallback = cb
            audioManager.registerAudioRecordingCallback(cb, Handler(Looper.getMainLooper()))
        }
    }

    override fun start() {
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            throw MicUnavailableException("startRecording failed", e)
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicUnavailableException("microphone is busy")
    }

    override fun read(buffer: FloatArray): Int {
        val want = minOf(buffer.size, shorts.size)
        val n = record.read(shorts, 0, want)
        if (n < 0) return -1
        for (i in 0 until n) buffer[i] = shorts[i] / 32768f
        return n
    }

    override fun close() {
        try { if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop() } catch (_: Exception) {}
        record.release()
        effects.forEach { try { it.release() } catch (_: Exception) {} }
        recordingCallback?.let { audioManager.unregisterAudioRecordingCallback(it) }
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
    }
}
