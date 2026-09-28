package com.example.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sin

object AudioSynthesizer {
    private const val TAG = "AudioSynthesizer"
    private const val SAMPLE_RATE = 44100
    private const val BITS_PER_SAMPLE = 16
    private const val CHANNELS = 2 // Stereo

    fun generatePremiumDefaultTracks(context: Context): List<Song> {
        val tracksDir = File(context.cacheDir, "premium_tracks").apply { mkdirs() }
        val songList = mutableListOf<Song>()

        // Track 1: Chasing Starbeams (Glass Chimes)
        val file1 = File(tracksDir, "chasing_starbeams.wav")
        if (!file1.exists()) {
            synthesizeTrack(
                file = file1,
                durationSeconds = 12,
                generators = listOf(
                    BellGenerator(523.25, 0.4, 0.8), // C5
                    BellGenerator(659.25, 0.3, 0.7), // E5
                    BellGenerator(783.99, 0.25, 0.6), // G5
                    BellGenerator(987.77, 0.15, 0.5)  // B5
                )
            )
        }
        if (file1.exists()) {
            songList.add(
                Song(
                    path = file1.absolutePath,
                    title = "Chasing Starbeams",
                    artist = "Glass Ensemble",
                    duration = 12000L,
                    album = "Liquid Spheres",
                    year = 2026,
                    genre = "Ambient Chimes"
                )
            )
        }

        // Track 2: Liquid Glass Resonance (Ambient Drone Chord)
        val file2 = File(tracksDir, "liquid_glass_resonance.wav")
        if (!file2.exists()) {
            synthesizeTrack(
                file = file2,
                durationSeconds = 16,
                generators = listOf(
                    DroneGenerator(220.00, 0.4), // A3
                    DroneGenerator(277.18, 0.3), // C#4
                    DroneGenerator(329.63, 0.3), // E4
                    DroneGenerator(440.00, 0.2)  // A4
                )
            )
        }
        if (file2.exists()) {
            songList.add(
                Song(
                    path = file2.absolutePath,
                    title = "Liquid Glass Resonance",
                    artist = "Reflective Waves",
                    duration = 16000L,
                    album = "Aura",
                    year = 2026,
                    genre = "Deep Ambient"
                )
            )
        }

        // Track 3: Velvet Silence (Midnight Chords)
        val file3 = File(tracksDir, "velvet_silence.wav")
        if (!file3.exists()) {
            synthesizeTrack(
                file = file3,
                durationSeconds = 14,
                generators = listOf(
                    BellGenerator(349.23, 0.4, 1.2), // F4
                    BellGenerator(440.00, 0.3, 1.0), // A4
                    BellGenerator(523.25, 0.3, 0.8), // C5
                    BellGenerator(587.33, 0.2, 0.6)  // D5
                )
            )
        }
        if (file3.exists()) {
            songList.add(
                Song(
                    path = file3.absolutePath,
                    title = "Velvet Silence",
                    artist = "Cosmic Slate",
                    duration = 14000L,
                    album = "Cosmos",
                    year = 2026,
                    genre = "Relaxation"
                )
            )
        }

        return songList
    }

    interface SoundGenerator {
        fun getValue(t: Double): Double
    }

    class BellGenerator(
        private val freq: Double,
        private val amplitude: Double,
        private val decay: Double
    ) : SoundGenerator {
        override fun getValue(t: Double): Double {
            // A sharp chime sound that decays exponentially
            val envelope = exp(-decay * t)
            // Add a slight vibrato
            val vibrato = 1.0 + 0.05 * sin(2.0 * Math.PI * 4.0 * t)
            return amplitude * envelope * sin(2.0 * Math.PI * freq * vibrato * t)
        }
    }

    class DroneGenerator(
        private val freq: Double,
        private val amplitude: Double
    ) : SoundGenerator {
        override fun getValue(t: Double): Double {
            // A soft, swelling ambient pad
            val attack = 3.0 // 3 seconds attack
            val decay = 2.0 // 2 seconds decay at end
            val duration = 16.0
            val envelope = when {
                t < attack -> t / attack
                t > (duration - decay) -> (duration - t) / decay
                else -> 1.0
            }
            // Multi-harmonic rich tone
            val fundamental = sin(2.0 * Math.PI * freq * t)
            val subHarmonic = 0.5 * sin(2.0 * Math.PI * (freq / 2.0) * t)
            val overtone = 0.35 * sin(2.0 * Math.PI * (freq * 2.0) * t)
            return amplitude * envelope * (fundamental + subHarmonic + overtone) / 1.85
        }
    }

    private fun synthesizeTrack(file: File, durationSeconds: Int, generators: List<SoundGenerator>) {
        val numSamples = SAMPLE_RATE * durationSeconds
        val subChunk2Size = numSamples * CHANNELS * (BITS_PER_SAMPLE / 8)
        val chunkSize = 36 + subChunk2Size

        var fos: FileOutputStream? = null
        try {
            fos = FileOutputStream(file)
            // 1. RIFF Header
            fos.write("RIFF".toByteArray())
            fos.write(intToByteArray(chunkSize))
            fos.write("WAVE".toByteArray())

            // 2. fmt Sub-chunk
            fos.write("fmt ".toByteArray())
            fos.write(intToByteArray(16)) // subChunk1Size for PCM
            fos.write(shortToByteArray(1)) // AudioFormat = 1 (PCM)
            fos.write(shortToByteArray(CHANNELS.toShort()))
            fos.write(intToByteArray(SAMPLE_RATE))
            val byteRate = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
            fos.write(intToByteArray(byteRate))
            val blockAlign = CHANNELS * (BITS_PER_SAMPLE / 8)
            fos.write(shortToByteArray(blockAlign.toShort()))
            fos.write(shortToByteArray(BITS_PER_SAMPLE.toShort()))

            // 3. data Sub-chunk
            fos.write("data".toByteArray())
            fos.write(intToByteArray(subChunk2Size))

            // 4. Synthesize Samples
            val buffer = ByteBuffer.allocate(4096).apply { order(ByteOrder.LITTLE_ENDIAN) }
            for (i in 0 until numSamples) {
                val t = i.toDouble() / SAMPLE_RATE
                var mixedSample = 0.0
                for (gen in generators) {
                    mixedSample += gen.getValue(t)
                }

                // Smooth out overall volume to prevent clipping
                mixedSample = mixedSample.coerceIn(-1.0, 1.0)
                val sampleValue = (mixedSample * 32767).toInt().toShort()

                // Write left channel
                if (!buffer.hasRemaining()) {
                    fos.write(buffer.array())
                    buffer.clear()
                }
                buffer.putShort(sampleValue)

                // Write right channel (with a slight 20ms phase delay or stereo modulation)
                var rightMixed = 0.0
                val rightT = t + 0.02 // 20ms delay for stereo width
                for (gen in generators) {
                    rightMixed += gen.getValue(rightT)
                }
                rightMixed = rightMixed.coerceIn(-1.0, 1.0)
                val rightSampleValue = (rightMixed * 32767).toInt().toShort()

                if (!buffer.hasRemaining()) {
                    fos.write(buffer.array())
                    buffer.clear()
                }
                buffer.putShort(rightSampleValue)
            }

            if (buffer.position() > 0) {
                fos.write(buffer.array(), 0, buffer.position())
            }

            Log.d(TAG, "Synthesized ambient track at: ${file.absolutePath}")
        } catch (e: IOException) {
            Log.e(TAG, "Failed to synthesize track: ${e.message}", e)
        } finally {
            try {
                fos?.close()
            } catch (e: IOException) {
                // ignore
            }
        }
    }

    private fun intToByteArray(value: Int): ByteArray {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
    }

    private fun shortToByteArray(value: Short): ByteArray {
        return ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value).array()
    }
}
