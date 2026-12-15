package com.zalavanraj.remote

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class KeySoundType {
    STANDARD,
    OK_ENTER,
    NAV_BACK,
    ROCKER,
    SPECIAL
}

class SoundEngine(context: Context) {
    private val prefs = context.getSharedPreferences("remote_prefs", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = prefs.getBoolean("sound_enabled", true)
        set(value) { prefs.edit().putBoolean("sound_enabled", value).apply() }

    private val soundPool: SoundPool
    private val soundIds = mutableMapOf<KeySoundType, Int>()

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()

        val cache = context.cacheDir
        soundIds[KeySoundType.STANDARD] = loadTone(cache, "k_std.wav", 24, 980.0, 2100.0, 0.35, 160.0)
        soundIds[KeySoundType.OK_ENTER] = loadTone(cache, "k_ok.wav", 34, 420.0, 960.0, 0.45, 110.0)
        soundIds[KeySoundType.NAV_BACK] = loadTone(cache, "k_nav.wav", 22, 1380.0, 2600.0, 0.32, 180.0)
        soundIds[KeySoundType.ROCKER] = loadTone(cache, "k_rck.wav", 18, 1650.0, 3000.0, 0.25, 220.0)
        soundIds[KeySoundType.SPECIAL] = loadTone(cache, "k_spc.wav", 30, 680.0, 1520.0, 0.40, 125.0)
    }

    private fun loadTone(
        dir: File, name: String, ms: Int,
        freq1: Double, freq2: Double, noiseMix: Double, decay: Double
    ): Int {
        val file = File(dir, name)
        val sr = 44100
        val count = (sr * ms) / 1000
        val pcm = ShortArray(count)
        val rng = Random(name.hashCode())
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = exp(-t * decay)
            val clickEnv = exp(-t * 950.0)
            val body = sin(2.0 * PI * freq1 * t) * 0.65 + sin(2.0 * PI * freq2 * t) * 0.35
            val transient = (rng.nextDouble() * 2.0 - 1.0) * noiseMix * clickEnv
            val sample = ((body * env * 0.72 + transient) * 26000.0).toInt().coerceIn(-32767, 32767)
            pcm[i] = sample.toShort()
        }
        writeWav(file, pcm, sr)
        return soundPool.load(file.absolutePath, 1)
    }

    private fun writeWav(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataSize = pcm.size * 2
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray())
        buf.putInt(dataSize)
        pcm.forEach { buf.putShort(it) }
        FileOutputStream(file).use { it.write(buf.array()) }
    }

    fun play(type: KeySoundType) {
        if (!enabled) return
        val id = soundIds[type] ?: return
        soundPool.play(id, 0.85f, 0.85f, 1, 0, 1.0f)
    }

    fun release() {
        soundPool.release()
    }
}
