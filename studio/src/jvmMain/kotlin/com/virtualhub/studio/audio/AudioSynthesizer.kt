package com.virtualhub.studio.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.random.Random

/**
 * Procedural PCM 16-bit 44.1kHz mono audio synthesizer for POS mechanical sounds.
 * Provides realistic acoustic modeling of cutters, solenoids, and buzzers without external media dependencies.
 */
object AudioSynthesizer {

    const val SAMPLE_RATE = 44100

    /**
     * Synthesizes mechanical cutter sound (~120ms):
     * Sharp scissor blade scrape followed by high-frequency metallic snap and motor friction.
     */
    fun synthesizeCutterWav(): ByteArray {
        val durationSec = 0.125
        val totalSamples = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(totalSamples)

        val random = Random(42)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            // Metallic scrape: band-limited filtered noise + dual sine components
            val noise = (random.nextDouble() * 2.0 - 1.0)
            val metallic1 = sin(2.0 * PI * 2800.0 * t)
            val metallic2 = sin(2.0 * PI * 4200.0 * t)

            // Dynamic amplitude envelope: fast attack (5ms), sharp decay, secondary release thump
            val attack = (t / 0.005).coerceIn(0.0, 1.0)
            val decay = exp(-t / 0.035)
            val release = if (t > 0.06) exp(-(t - 0.06) / 0.02) * 0.4 else 0.0

            val sampleVal = (noise * 0.4 + metallic1 * 0.35 + metallic2 * 0.25) * attack * (decay + release)
            pcm[i] = (sampleVal.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.85).toInt().toShort()
        }

        return createWavContainer(pcm)
    }

    /**
     * Synthesizes solenoid drawer kick sound (~85ms):
     * Deep punchy electromagnetic coil pulse followed by mechanical latch spring reverberation.
     */
    fun synthesizeSolenoidWav(): ByteArray {
        val durationSec = 0.085
        val totalSamples = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(totalSamples)

        val random = Random(1337)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            // Low-end punch (pitch drop 160Hz -> 65Hz)
            val instantaneousFreq = 160.0 - 95.0 * (t / durationSec).coerceIn(0.0, 1.0)
            val phase = 2.0 * PI * instantaneousFreq * t
            val punch = sin(phase)

            // Metallic transient click at onset
            val click = if (t < 0.008) (random.nextDouble() * 2.0 - 1.0) * (1.0 - t / 0.008) else 0.0

            val attack = (t / 0.002).coerceIn(0.0, 1.0)
            val decay = exp(-t / 0.022)

            val sampleVal = (punch * 0.75 + click * 0.25) * attack * decay
            pcm[i] = (sampleVal.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.9).toInt().toShort()
        }

        return createWavContainer(pcm)
    }

    /**
     * Synthesizes warning alarm buzzer (~150ms):
     * Clean 2400Hz alert tone with rapid envelope for POS fault notifications.
     */
    fun synthesizeAlarmWav(): ByteArray {
        val durationSec = 0.150
        val totalSamples = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(totalSamples)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val sine = sin(2.0 * PI * 2400.0 * t)
            val harmonic = sin(2.0 * PI * 4800.0 * t) * 0.2

            // Envelope with 10ms attack and 20ms release
            val attack = (t / 0.010).coerceIn(0.0, 1.0)
            val release = ((durationSec - t) / 0.020).coerceIn(0.0, 1.0)

            val sampleVal = (sine + harmonic) * attack * release
            pcm[i] = (sampleVal.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.7).toInt().toShort()
        }

        return createWavContainer(pcm)
    }

    /**
     * Wraps raw 16-bit mono 44.1kHz PCM samples into a standard RIFF/WAVE container.
     */
    fun createWavContainer(pcmSamples: ShortArray): ByteArray {
        val dataSize = pcmSamples.size * 2
        val totalSize = 36 + dataSize

        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)

        // RIFF Header
        buffer.put('R'.code.toByte())
        buffer.put('I'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.putInt(totalSize)

        // WAVE
        buffer.put('W'.code.toByte())
        buffer.put('A'.code.toByte())
        buffer.put('V'.code.toByte())
        buffer.put('E'.code.toByte())

        // fmt subchunk
        buffer.put('f'.code.toByte())
        buffer.put('m'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put(' '.code.toByte())
        buffer.putInt(16) // Subchunk1Size for PCM
        buffer.putShort(1.toShort()) // AudioFormat 1 = PCM
        buffer.putShort(1.toShort()) // NumChannels = 1 (Mono)
        buffer.putInt(SAMPLE_RATE) // SampleRate = 44100
        buffer.putInt(SAMPLE_RATE * 2) // ByteRate = SampleRate * NumChannels * BitsPerSample/8
        buffer.putShort(2.toShort()) // BlockAlign = NumChannels * BitsPerSample/8
        buffer.putShort(16.toShort()) // BitsPerSample = 16

        // data subchunk
        buffer.put('d'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.putInt(dataSize)

        for (sample in pcmSamples) {
            buffer.putShort(sample)
        }

        return buffer.array()
    }
}
