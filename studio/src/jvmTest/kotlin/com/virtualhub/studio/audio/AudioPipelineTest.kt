package com.virtualhub.studio.audio

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AudioPipelineTest {

    @Test
    fun testSynthesizerGeneratesValidWavHeaders() {
        val cutterWav = AudioSynthesizer.synthesizeCutterWav()
        val solenoidWav = AudioSynthesizer.synthesizeSolenoidWav()
        val alarmWav = AudioSynthesizer.synthesizeAlarmWav()

        assertTrue(cutterWav.size > 44, "Cutter WAV must have data beyond header")
        assertTrue(solenoidWav.size > 44, "Solenoid WAV must have data beyond header")
        assertTrue(alarmWav.size > 44, "Alarm WAV must have data beyond header")

        // Verify RIFF signature
        assertEquals('R'.code.toByte(), cutterWav[0])
        assertEquals('I'.code.toByte(), cutterWav[1])
        assertEquals('F'.code.toByte(), cutterWav[2])
        assertEquals('F'.code.toByte(), cutterWav[3])

        // Verify WAVE signature
        assertEquals('W'.code.toByte(), cutterWav[8])
        assertEquals('A'.code.toByte(), cutterWav[9])
        assertEquals('V'.code.toByte(), cutterWav[10])
        assertEquals('E'.code.toByte(), cutterWav[11])

        // Write to resources directory if running in dev environment
        val resourcesDir = File("src/jvmMain/resources/audio")
        if (resourcesDir.exists() || resourcesDir.mkdirs()) {
            File(resourcesDir, "cutter_mechanical.wav").writeBytes(cutterWav)
            File(resourcesDir, "solenoid_kick.wav").writeBytes(solenoidWav)
            File(resourcesDir, "alarm_beep.wav").writeBytes(alarmWav)
        }
    }

    @Test
    fun testAudioPipelinePlaybackDoesNotCrash() {
        val pipeline = AudioPipeline(isMuted = false)
        // Testing that playing sound effects dispatches without throwing exceptions
        pipeline.playCutter()
        pipeline.playDrawer()
        pipeline.playAlarm()

        pipeline.isMuted = true
        pipeline.playCutter()

        pipeline.close()
    }
}
