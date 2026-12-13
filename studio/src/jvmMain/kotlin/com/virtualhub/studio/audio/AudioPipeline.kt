package com.virtualhub.studio.audio

import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.SourceDataLine

enum class SoundEffect {
    CUTTER,
    SOLENOID,
    ALARM
}

/**
 * Ultra low-latency (< 30ms) mechanical audio pipeline for POS peripherals.
 * Pre-loads audio waveforms into RAM clips for instantaneous non-blocking playback upon opcode reception.
 */
class AudioPipeline(
    var isMuted: Boolean = false
) : AutoCloseable {

    private val clips = ConcurrentHashMap<SoundEffect, Clip>()
    private val rawBuffers = ConcurrentHashMap<SoundEffect, ByteArray>()

    init {
        initializeBuffers()
    }

    private fun initializeBuffers() {
        // Pre-cache raw WAV byte arrays from resources or procedural synthesis
        rawBuffers[SoundEffect.CUTTER] = loadResourceBytes("/audio/cutter_mechanical.wav")
            ?: AudioSynthesizer.synthesizeCutterWav()
        rawBuffers[SoundEffect.SOLENOID] = loadResourceBytes("/audio/solenoid_kick.wav")
            ?: AudioSynthesizer.synthesizeSolenoidWav()
        rawBuffers[SoundEffect.ALARM] = loadResourceBytes("/audio/alarm_beep.wav")
            ?: AudioSynthesizer.synthesizeAlarmWav()

        // Attempt pre-allocation of Clips for zero-latency playback
        for ((effect, bytes) in rawBuffers) {
            try {
                val clip = openClip(bytes)
                if (clip != null) {
                    clips[effect] = clip
                }
            } catch (ignored: Throwable) {
                // Audio device unavailable (e.g., headless CI environment), fallback synthesis will be used if needed
            }
        }
    }

    private fun loadResourceBytes(resourcePath: String): ByteArray? {
        return try {
            val stream = javaClass.getResourceAsStream(resourcePath) ?: return null
            stream.use { it.readBytes() }
        } catch (e: Exception) {
            null
        }
    }

    private fun openClip(wavBytes: ByteArray): Clip? {
        return try {
            val audioStream = AudioSystem.getAudioInputStream(ByteArrayInputStream(wavBytes))
            val clip = AudioSystem.getClip()
            clip.open(audioStream)
            clip
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * Dispatches sound effect immediately with sub-millisecond dispatch time.
     */
    fun play(effect: SoundEffect) {
        if (isMuted) return

        val clip = clips[effect]
        if (clip != null && clip.isOpen) {
            try {
                if (clip.isRunning) {
                    clip.stop()
                }
                clip.framePosition = 0
                clip.start()
                return
            } catch (e: Throwable) {
                // If clip fails, fall back to line synthesizer
            }
        }

        // Fallback: direct line playback in background thread (never blocks callers)
        val wavBytes = rawBuffers[effect] ?: return
        playDirectLineAsync(wavBytes)
    }

    fun playCutter() = play(SoundEffect.CUTTER)
    fun playDrawer() = play(SoundEffect.SOLENOID)
    fun playAlarm() = play(SoundEffect.ALARM)

    private fun playDirectLineAsync(wavBytes: ByteArray) {
        Thread {
            try {
                val audioStream = AudioSystem.getAudioInputStream(ByteArrayInputStream(wavBytes))
                val format = audioStream.format
                val line = AudioSystem.getSourceDataLine(format)
                line.open(format)
                line.start()

                val buffer = ByteArray(4096)
                var bytesRead: Int
                while (audioStream.read(buffer).also { bytesRead = it } != -1) {
                    line.write(buffer, 0, bytesRead)
                }
                line.drain()
                line.stop()
                line.close()
            } catch (ignored: Throwable) {
                // Suppress audio failure in headless environment
            }
        }.apply {
            isDaemon = true
            name = "AudioPipeline-Fallback"
            start()
        }
    }

    override fun close() {
        for ((_, clip) in clips) {
            try {
                if (clip.isRunning) clip.stop()
                clip.close()
            } catch (ignored: Throwable) {}
        }
        clips.clear()
        rawBuffers.clear()
    }
}
