package net.kristopherjohnson.droner

import net.kristopherjohnson.droner.audio.CelloDroneDSP
import net.kristopherjohnson.droner.model.MusicalPitch
import net.kristopherjohnson.droner.model.NoteName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class CelloDroneDSPTest {
    private val sampleRate = 48_000.0

    private fun channelRms(interleaved: FloatArray, channel: Int, startFrame: Int = 0): Double {
        val totalFrames = interleaved.size / 2
        val count = totalFrames - startFrame
        if (count <= 0) return 0.0
        var sumSq = 0.0
        for (i in startFrame until totalFrames) {
            val sample = interleaved[i * 2 + channel].toDouble()
            sumSq += sample * sample
        }
        return sqrt(sumSq / count)
    }

    private fun leftHighFrequencyEnergy(interleaved: FloatArray): Double {
        val frames = interleaved.size / 2
        if (frames <= 1) return 0.0
        var sumSq = 0.0
        for (i in 1 until frames) {
            val diff = interleaved[i * 2].toDouble() - interleaved[(i - 1) * 2].toDouble()
            sumSq += diff * diff
        }
        return sqrt(sumSq / (frames - 1))
    }

    @Test
    fun stoppedEngineProducesSilence() {
        val dsp = CelloDroneDSP(sampleRate)
        val frames = 2048
        val output = FloatArray(frames * 2) { 1.0f }

        dsp.renderInterleaved(
            output = output,
            frameCount = frames,
            isPlaying = false,
            targetFrequencyHz = 65.41,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.5,
            targetChorusLevel = 0.4,
            targetChorusSpeedHz = 0.35
        )

        assertEquals(0.0, channelRms(output, 0), 0.0)
        assertEquals(0.0, channelRms(output, 1), 0.0)
        assertEquals(0.0, dsp.currentEnvelope, 0.0)
    }

    @Test
    fun fadeInAndFadeOutSpanMultipleSeconds() {
        val dsp = CelloDroneDSP(sampleRate)
        val halfSecond = (sampleRate * 0.5).toInt()
        val bufHalf = FloatArray(halfSecond * 2)

        dsp.renderInterleaved(
            output = bufHalf,
            frameCount = halfSecond,
            isPlaying = true,
            targetFrequencyHz = 65.41,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.0,
            targetChorusLevel = 0.3,
            targetChorusSpeedHz = 0.3
        )
        assertTrue(dsp.currentEnvelope > 0.005)
        assertTrue(dsp.currentEnvelope < 0.35)

        val remaining = (sampleRate * 2.5).toInt()
        val bufFull = FloatArray(remaining * 2)
        dsp.renderInterleaved(
            output = bufFull,
            frameCount = remaining,
            isPlaying = true,
            targetFrequencyHz = 65.41,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.0,
            targetChorusLevel = 0.3,
            targetChorusSpeedHz = 0.3
        )
        assertEquals(1.0, dsp.currentEnvelope, 1e-6)
        assertTrue(channelRms(bufFull, 0, remaining - 4096) > 0.05)

        // Mid fade-out after 1.0s
        val oneSecond = sampleRate.toInt()
        val bufMidOut = FloatArray(oneSecond * 2)
        dsp.renderInterleaved(
            output = bufMidOut,
            frameCount = oneSecond,
            isPlaying = false,
            targetFrequencyHz = 65.41,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.0,
            targetChorusLevel = 0.3,
            targetChorusSpeedHz = 0.3
        )
        assertTrue(dsp.currentEnvelope > 0.1)
        assertTrue(dsp.currentEnvelope < 0.9)

        // Complete fade-out (with reverb at 0 -> exact silence after dry envelope ends)
        val twoSeconds = (sampleRate * 2.0).toInt()
        val bufEnd = FloatArray(twoSeconds * 2)
        dsp.renderInterleaved(
            output = bufEnd,
            frameCount = twoSeconds,
            isPlaying = false,
            targetFrequencyHz = 65.41,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.0,
            targetChorusLevel = 0.3,
            targetChorusSpeedHz = 0.3
        )
        assertEquals(0.0, dsp.currentEnvelope, 0.0)
        assertEquals(0.0, channelRms(bufEnd, 0, twoSeconds - 1024), 0.0)
    }

    @Test
    fun lowPassFilterAttenuatesHighHarmonics() {
        val warmup = (sampleRate * 3.0).toInt()
        val measure = 16_384

        fun renderAtCutoff(cutoffHz: Double): FloatArray {
            val dsp = CelloDroneDSP(
                sampleRate = sampleRate,
                initialCutoffHz = cutoffHz,
                initialReverbLevel = 0.0,
                initialChorusLevel = 0.0
            )
            val warmBuf = FloatArray(warmup * 2)
            dsp.renderInterleaved(
                output = warmBuf,
                frameCount = warmup,
                isPlaying = true,
                targetFrequencyHz = 130.81,
                targetVolume = 0.8,
                targetCutoffHz = cutoffHz,
                targetReverbLevel = 0.0,
                targetChorusLevel = 0.0,
                targetChorusSpeedHz = 0.3
            )
            val measBuf = FloatArray(measure * 2)
            dsp.renderInterleaved(
                output = measBuf,
                frameCount = measure,
                isPlaying = true,
                targetFrequencyHz = 130.81,
                targetVolume = 0.8,
                targetCutoffHz = cutoffHz,
                targetReverbLevel = 0.0,
                targetChorusLevel = 0.0,
                targetChorusSpeedHz = 0.3
            )
            return measBuf
        }

        val darkHF = leftHighFrequencyEnergy(renderAtCutoff(180.0))
        val brightHF = leftHighFrequencyEnergy(renderAtCutoff(6000.0))

        assertTrue("Expected brightHF ($brightHF) > darkHF * 2.5 ($darkHF)", brightHF > darkHF * 2.5)
    }

    @Test
    fun chorusCreatesStereoWidth() {
        val dsp = CelloDroneDSP(sampleRate = sampleRate, initialReverbLevel = 0.0)
        val frames = (sampleRate * 3.0).toInt()
        val output = FloatArray(frames * 2)

        dsp.renderInterleaved(
            output = output,
            frameCount = frames,
            isPlaying = true,
            targetFrequencyHz = 65.41,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.0,
            targetChorusLevel = 0.8,
            targetChorusSpeedHz = 0.6
        )

        var sumDiffSq = 0.0
        val count = 8192
        val start = frames - count
        for (i in start until frames) {
            val diff = output[i * 2].toDouble() - output[i * 2 + 1].toDouble()
            sumDiffSq += diff * diff
        }
        val diffRms = sqrt(sumDiffSq / count)
        assertTrue("Expected stereo diff RMS > 0.01, got $diffRms", diffRms > 0.01)
    }

    @Test
    fun reverbProducesNaturalTailAfterFadeOut() {
        val dsp = CelloDroneDSP(sampleRate = sampleRate, initialReverbLevel = 0.8)
        val playFrames = (sampleRate * 3.0).toInt()
        val playBuf = FloatArray(playFrames * 2)
        dsp.renderInterleaved(
            output = playBuf,
            frameCount = playFrames,
            isPlaying = true,
            targetFrequencyHz = 98.0,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.8,
            targetChorusLevel = 0.2,
            targetChorusSpeedHz = 0.3
        )

        // Render full 2.5s fade-out + 0.5s into reverb tail
        val fadeOutFrames = (sampleRate * 3.0).toInt()
        val fadeOutBuf = FloatArray(fadeOutFrames * 2)
        dsp.renderInterleaved(
            output = fadeOutBuf,
            frameCount = fadeOutFrames,
            isPlaying = false,
            targetFrequencyHz = 98.0,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.8,
            targetChorusLevel = 0.2,
            targetChorusSpeedHz = 0.3
        )
        assertEquals(0.0, dsp.currentEnvelope, 0.0)
        // Tail should still have audible energy right after dry envelope hits zero
        val tailRms = channelRms(fadeOutBuf, 0, fadeOutFrames - 4096)
        assertTrue("Expected audible reverb tail > 0.001, got $tailRms", tailRms > 0.001)

        // After full tail duration elapses, output reaches exact silence
        val afterTailFrames = (sampleRate * 3.5).toInt()
        val afterTailBuf = FloatArray(afterTailFrames * 2)
        dsp.renderInterleaved(
            output = afterTailBuf,
            frameCount = afterTailFrames,
            isPlaying = false,
            targetFrequencyHz = 98.0,
            targetVolume = 0.8,
            targetCutoffHz = 3200.0,
            targetReverbLevel = 0.8,
            targetChorusLevel = 0.2,
            targetChorusSpeedHz = 0.3
        )
        assertEquals(0.0, channelRms(afterTailBuf, 0, afterTailFrames - 1024), 0.0)
    }

    @Test
    fun allOctavesRenderFiniteBoundedAudio() {
        val frames = (sampleRate * 0.25).toInt()
        val output = FloatArray(frames * 2)

        for (octave in MusicalPitch.VALID_OCTAVES) {
            val pitch = MusicalPitch(NoteName.C, octave)
            val dsp = CelloDroneDSP(sampleRate = sampleRate, initialFrequencyHz = pitch.frequencyHz)
            dsp.renderInterleaved(
                output = output,
                frameCount = frames,
                isPlaying = true,
                targetFrequencyHz = pitch.frequencyHz,
                targetVolume = 1.0,
                targetCutoffHz = 12_000.0,
                targetReverbLevel = 1.0,
                targetChorusLevel = 1.0,
                targetChorusSpeedHz = 3.0
            )
            for (sample in output) {
                assertTrue("Sample must be finite", sample.isFinite())
                assertTrue("Sample must be bounded in [-1, 1]", abs(sample) <= 1.0f)
            }
        }
    }
}
