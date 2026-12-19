package com.diriabas.puremusicplayer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Software EQ applied to decoded PCM inside Media3, independent of Android AudioEffect support. */
@androidx.media3.common.util.UnstableApi
class SoftwareEqualizerAudioProcessor : BaseAudioProcessor() {

    data class Settings(
        val enabled: Boolean = true,
        val levelsDb: List<Int> = List(10) { 0 },
        // UI scale: 0..100. 0 = no bass boost, 100 = +12 dB.
        val bass: Int = 0,
        val virtualizer: Int = 0
    )

    private data class Coefficients(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double
    )

    private data class State(var z1: Double = 0.0, var z2: Double = 0.0)

    private val settings = AtomicReference(Settings())
    private val frequencies = doubleArrayOf(
        31.0, 62.0, 125.0, 250.0, 500.0,
        1000.0, 2000.0, 4000.0, 8000.0, 16000.0
    )

    private var appliedSettings: Settings? = null
    private var coefficients = emptyArray<Coefficients>()
    private var filterStates = emptyArray<Array<State>>()
    private var sampleRate = 44100
    private var channels = 2
    private var bytesPerSample = 2
    private var pcmFloat = false
    private var limiterGain = 1.0
    private val preampGain = 1.4125375 // +3 dB total, with peak limiting below

    /** Keep bass on the same 0..100 scale as the MainActivity slider. */
    fun updateSettings(enabled: Boolean, levels: IntArray, bass: Int, virtualizer: Int) {
        settings.set(
            Settings(
                enabled = enabled,
                levelsDb = (0 until 10).map {
                    levels.getOrElse(it) { 0 }.coerceIn(-12, 12)
                },
                bass = bass.coerceIn(0, 100),
                virtualizer = virtualizer.coerceIn(0, 100)
            )
        )
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }

        pcmFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        bytesPerSample = if (pcmFloat) 4 else 2
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        limiterGain = 1.0
        rebuildFilters(settings.get())
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val inputBytes = inputBuffer.remaining()
        if (inputBytes == 0) return

        val current = settings.get()
        if (current != appliedSettings) rebuildFilters(current)

        // True clean path: when EQ is disabled, copy decoded PCM unchanged.
        // No preamp, limiter, virtualizer, or other DSP is applied.
        if (!current.enabled) {
            val output = replaceOutputBuffer(inputBytes).order(ByteOrder.nativeOrder())
            output.put(inputBuffer)
            inputBuffer.position(inputBuffer.limit())
            output.flip()
            return
        }

        val output = replaceOutputBuffer(inputBytes).order(ByteOrder.nativeOrder())
        val source = inputBuffer.order(ByteOrder.nativeOrder())
        val frameBytes = channels * bytesPerSample
        val usableBytes = inputBytes - (inputBytes % frameBytes)
        val width = 1.0 + (current.virtualizer / 100.0) * 0.65
        val frame = DoubleArray(channels)
        val limiterCeiling = 0.94
        val releaseCoefficient = kotlin.math.exp(-1.0 / (sampleRate * 0.08))

        var offset = 0
        while (offset < usableBytes) {
            for (channel in 0 until channels) {
                var sample = if (pcmFloat) {
                    source.getFloat().toDouble().coerceIn(-1.0, 1.0)
                } else {
                    source.getShort().toDouble() / 32768.0
                }

                // Apply EQ only when enabled.
                if (current.enabled) {
                    for (filter in coefficients.indices) {
                        val c = coefficients[filter]
                        val state = filterStates[channel][filter]
                        // Transposed Direct Form II biquad.
                        val y = c.b0 * sample + state.z1
                        state.z1 = c.b1 * sample - c.a1 * y + state.z2
                        state.z2 = c.b2 * sample - c.a2 * y
                        sample = y
                    }
                }

                // Global +3 dB preamp; the linked limiter below prevents digital clipping.
                frame[channel] = sample * preampGain
            }

            if (current.enabled && channels >= 2 && current.virtualizer > 0) {
                val left = frame[0]
                val right = frame[1]
                val mid = (left + right) * 0.5
                val side = (left - right) * 0.5 * width
                frame[0] = mid + side
                frame[1] = mid - side
            }

            // Use one linked gain value for all channels so stereo balance is preserved.
            // Gain reduction is immediate; recovery is smoothed over approximately 80 ms.
            val peak = frame.maxOf { abs(it) }
            val targetGain = if (peak > limiterCeiling) limiterCeiling / peak else 1.0
            limiterGain = if (targetGain < limiterGain) {
                targetGain
            } else {
                targetGain + (limiterGain - targetGain) * releaseCoefficient
            }

            for (channel in 0 until channels) {
                val limitedSample = frame[channel] * limiterGain
                val safe = limitedSample.coerceIn(-0.999969, 0.999969)

                if (pcmFloat) {
                    output.putFloat(safe.toFloat())
                } else {
                    val pcm = (safe * 32768.0).toInt()
                    output.putShort(pcm.toShort())
                }
            }

            offset += frameBytes
        }

        // Preserve any incomplete trailing bytes unchanged (normally there are none).
        while (source.hasRemaining()) output.put(source.get())
        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    private fun rebuildFilters(value: Settings) {
        val built = ArrayList<Coefficients>(11)

        if (value.enabled) {
            // Map the UI's 0..100 bass slider to 0..+12 dB.
            val bassGainDb = value.bass / 100.0 * 12.0
            built += lowShelf(140.0, 0.707, bassGainDb)

            for (i in frequencies.indices) {
                val frequency = frequencies[i].coerceAtMost(sampleRate * 0.45)
                built += peaking(frequency, 1.0, value.levelsDb[i].toDouble())
            }
        }

        coefficients = built.toTypedArray()
        filterStates = Array(channels) { Array(coefficients.size) { State() } }
        appliedSettings = value
    }

    private fun lowShelf(frequency: Double, slope: Double, gainDb: Double): Coefficients {
        if (gainDb == 0.0) return Coefficients(1.0, 0.0, 0.0, 0.0, 0.0)

        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * frequency.coerceAtMost(sampleRate * 0.40) / sampleRate
        val cosW = cos(w0)
        val sinW = sin(w0)
        val alpha = sinW / 2.0 * sqrt(
            (a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0
        )
        val beta = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) + (a - 1.0) * cosW + beta

        return Coefficients(
            a * ((a + 1.0) - (a - 1.0) * cosW + beta) / a0,
            2.0 * a * ((a - 1.0) - (a + 1.0) * cosW) / a0,
            a * ((a + 1.0) - (a - 1.0) * cosW - beta) / a0,
            -2.0 * ((a - 1.0) + (a + 1.0) * cosW) / a0,
            ((a + 1.0) + (a - 1.0) * cosW - beta) / a0
        )
    }

    private fun peaking(frequency: Double, q: Double, gainDb: Double): Coefficients {
        if (gainDb == 0.0) return Coefficients(1.0, 0.0, 0.0, 0.0, 0.0)

        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * frequency / sampleRate
        val alpha = sin(w0) / (2.0 * q)
        val cosW = cos(w0)
        val a0 = 1.0 + alpha / a

        return Coefficients(
            (1.0 + alpha * a) / a0,
            (-2.0 * cosW) / a0,
            (1.0 - alpha * a) / a0,
            (-2.0 * cosW) / a0,
            (1.0 - alpha / a) / a0
        )
    }
}
