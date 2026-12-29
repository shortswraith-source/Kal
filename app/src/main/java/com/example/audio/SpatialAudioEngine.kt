package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.core.WeaponId
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural 3D spatial audio engine with stereo panning, distance attenuation,
 * indoor bunker echo reverb, unique firearm signatures, surface-aware footsteps,
 * explosions, reload mechanics, and tactical hit/kill feedback.
 */
class SpatialAudioEngine {
    private val sampleRate = 22050
    private val executor = Executors.newFixedThreadPool(4)
    private var masterVolume = 0.85f
    private var muted = false

    private val rifleBuf = synthGunshot(0.32f, 145f, 0.9f, 14f, 0.08f)
    private val smgBuf = synthGunshot(0.18f, 220f, 0.72f, 22f, 0.05f)
    private val sniperBuf = synthGunshot(0.62f, 82f, 1.0f, 7.5f, 0.16f)
    private val pistolBuf = synthGunshot(0.22f, 190f, 0.78f, 18f, 0.06f)
    private val explosionBuf = synthExplosion(1.15f)
    private val hitBuf = synthTone(0.06f, 1650f, 2200f, 0.35f)
    private val headshotBuf = synthHeadshot(0.18f)
    private val reloadBuf = synthReload(0.28f)
    private val footConcreteBuf = synthFootstep(0.09f, false)
    private val footWetBuf = synthFootstep(0.13f, true)
    private val radioBeepBuf = synthTone(0.09f, 1180f, 1420f, 0.25f)
    private val shatterBuf = synthShatter(0.34f)
    private val grenadeBounceBuf = synthTone(0.07f, 480f, 260f, 0.4f)
    private val streakChimeBuf = synthTone(0.26f, 660f, 1320f, 0.38f)
    private val meleeBuf = synthGunshot(0.14f, 90f, 0.65f, 30f, 0.0f)

    fun setVolume(vol: Float) {
        masterVolume = vol.coerceIn(0f, 1f)
    }

    fun setMuted(m: Boolean) {
        muted = m
    }

    fun playWeaponFire(weapon: WeaponId, pan: Float = 0f, gain: Float = 1f, indoorEcho: Boolean = false) {
        val buf = when (weapon) {
            WeaponId.M4A1 -> rifleBuf
            WeaponId.MP7A2 -> smgBuf
            WeaponId.M2010 -> sniperBuf
            WeaponId.M9A3 -> pistolBuf
        }
        playBuffer(buf, pan, gain * 0.9f, indoorEcho)
    }

    fun playSpatialShot(
        weapon: WeaponId,
        srcX: Float, srcZ: Float,
        listenerX: Float, listenerZ: Float, listenerYawDeg: Float,
        indoorEcho: Boolean
    ) {
        val (pan, att) = spatialize(srcX, srcZ, listenerX, listenerZ, listenerYawDeg, 55f)
        if (att < 0.04f) return
        playWeaponFire(weapon, pan, att * 0.58f, indoorEcho)
    }

    fun playExplosion(srcX: Float, srcZ: Float, lx: Float, lz: Float, lYaw: Float, indoorEcho: Boolean) {
        val (pan, att) = spatialize(srcX, srcZ, lx, lz, lYaw, 85f)
        playBuffer(explosionBuf, pan, max(0.32f, att * 1.1f), indoorEcho)
    }

    fun playHit(headshot: Boolean) {
        playBuffer(if (headshot) headshotBuf else hitBuf, 0f, 0.55f, false)
    }

    fun playStreakChime() {
        playBuffer(streakChimeBuf, 0f, 0.48f, false)
    }

    fun playMeleeThud() {
        playBuffer(meleeBuf, 0f, 0.72f, false)
    }

    fun playReload() {
        playBuffer(reloadBuf, 0f, 0.5f, false)
    }

    fun playFootstep(wetSurface: Boolean, indoorEcho: Boolean) {
        playBuffer(if (wetSurface) footWetBuf else footConcreteBuf, 0f, 0.28f, indoorEcho)
    }

    fun playRadioBeep() {
        playBuffer(radioBeepBuf, 0f, 0.35f, false)
    }

    fun playWoodShatter(srcX: Float, srcZ: Float, lx: Float, lz: Float, lYaw: Float) {
        val (pan, att) = spatialize(srcX, srcZ, lx, lz, lYaw, 45f)
        if (att > 0.05f) playBuffer(shatterBuf, pan, att * 0.7f, false)
    }

    fun playGrenadeBounce(srcX: Float, srcZ: Float, lx: Float, lz: Float, lYaw: Float) {
        val (pan, att) = spatialize(srcX, srcZ, lx, lz, lYaw, 35f)
        if (att > 0.05f) playBuffer(grenadeBounceBuf, pan, att * 0.55f, false)
    }

    fun release() {
        try {
            executor.shutdownNow()
        } catch (_: Exception) {
        }
    }

    private fun spatialize(
        sx: Float, sz: Float,
        lx: Float, lz: Float, yawDeg: Float,
        maxRange: Float
    ): Pair<Float, Float> {
        val dx = sx - lx
        val dz = sz - lz
        val dist = kotlin.math.sqrt(dx * dx + dz * dz)
        val att = (1f - dist / maxRange).coerceIn(0f, 1f)
        val yawRad = yawDeg * 0.0174532925f
        val rx = cos(yawRad)
        val rz = sin(yawRad)
        val dotRight = (dx * rx + dz * rz) / max(dist, 0.01f)
        val pan = dotRight.coerceIn(-1f, 1f)
        return Pair(pan, att * att)
    }

    private fun playBuffer(src: ShortArray, pan: Float, gain: Float, indoorEcho: Boolean) {
        if (muted || masterVolume <= 0.01f || gain <= 0.02f) return
        try {
            executor.execute {
                try {
                    val leftGain = (1f - max(0f, pan) * 0.75f) * gain * masterVolume
                    val rightGain = (1f + min(0f, pan) * 0.75f) * gain * masterVolume
                    val delaySamples = if (indoorEcho) (sampleRate * 0.095f).toInt() else 0
                    val totalFrames = src.size + delaySamples
                    val stereo = ShortArray(totalFrames * 2)
                    for (i in 0 until src.size) {
                        val s = src[i].toFloat()
                        stereo[i * 2] = (s * leftGain).toInt().coerceIn(-32767, 32767).toShort()
                        stereo[i * 2 + 1] = (s * rightGain).toInt().coerceIn(-32767, 32767).toShort()
                    }
                    if (indoorEcho) {
                        for (i in 0 until src.size) {
                            val idx = (i + delaySamples) * 2
                            val e = src[i].toFloat() * 0.34f
                            stereo[idx] = (stereo[idx] + e * leftGain).toInt().coerceIn(-32767, 32767).toShort()
                            stereo[idx + 1] = (stereo[idx + 1] + e * rightGain).toInt().coerceIn(-32767, 32767).toShort()
                        }
                    }

                    val byteCount = stereo.size * 2
                    val track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                .build()
                        )
                        .setBufferSizeInBytes(max(byteCount, 2048))
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()
                    track.write(stereo, 0, stereo.size)
                    track.play()
                    val sleepMs = (totalFrames * 1000L / sampleRate) + 35L
                    Thread.sleep(sleepMs.coerceAtMost(1500L))
                    track.stop()
                    track.release()
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun synthGunshot(dur: Float, bodyFreq: Float, punch: Float, decay: Float, tailAmt: Float): ShortArray {
        val n = (sampleRate * dur).toInt()
        val out = ShortArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val env = exp(-t * decay)
            val snap = exp(-t * 95f) * punch
            val noise = Random.nextFloat() * 2f - 1f
            lp += (noise - lp) * 0.28f
            val body = sin(2.0 * PI * bodyFreq * exp(-t * 14f) * t).toFloat() * exp(-t * 22f)
            val echoTail = noise * exp(-t * 5.2f) * tailAmt
            val sample = (noise * snap * 0.72f + lp * env * 0.55f + body * 0.65f + echoTail)
            out[i] = (sample * 28000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthExplosion(dur: Float): ShortArray {
        val n = (sampleRate * dur).toInt()
        val out = ShortArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val noise = Random.nextFloat() * 2f - 1f
            lp += (noise - lp) * (0.08f + exp(-t * 6f) * 0.35f)
            val boom = sin(2.0 * PI * 48f * exp(-t * 2.5f) * t).toFloat() * exp(-t * 3.8f)
            val crack = noise * exp(-t * 18f) * 0.7f
            val s = (lp * exp(-t * 2.8f) * 0.95f + boom * 0.85f + crack)
            out[i] = (s * 30000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthTone(dur: Float, f0: Float, f1: Float, amp: Float): ShortArray {
        val n = (sampleRate * dur).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val f = f0 + (f1 - f0) * (t / dur)
            val env = exp(-t * 28f)
            out[i] = (sin(2.0 * PI * f * t) * env * amp * 30000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthHeadshot(dur: Float): ShortArray {
        val n = (sampleRate * dur).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val env = exp(-t * 22f)
            val ping = sin(2.0 * PI * 2420f * t) * 0.55 + sin(2.0 * PI * 3650f * t) * 0.35
            out[i] = (ping * env * 25000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthReload(dur: Float): ShortArray {
        val n = (sampleRate * dur).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val click1 = if (t < 0.045f) (Random.nextFloat() * 2f - 1f) * exp(-t * 90f) else 0f
            val click2 = if (t > 0.14f && t < 0.21f) sin(2.0 * PI * 920f * (t - 0.14f)).toFloat() * exp(-(t - 0.14f) * 80f) else 0f
            out[i] = ((click1 * 0.6f + click2 * 0.5f) * 26000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthFootstep(dur: Float, wet: Boolean): ShortArray {
        val n = (sampleRate * dur).toInt()
        val out = ShortArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val noise = Random.nextFloat() * 2f - 1f
            lp += (noise - lp) * if (wet) 0.45f else 0.16f
            val thud = if (wet) 0f else sin(2.0 * PI * 95f * t).toFloat() * exp(-t * 42f) * 0.4f
            val env = exp(-t * if (wet) 24f else 36f)
            out[i] = ((lp * env + thud) * 18000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthShatter(dur: Float): ShortArray {
        val n = (sampleRate * dur).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val noise = Random.nextFloat() * 2f - 1f
            val crack = sin(2.0 * PI * 320f * exp(-t * 9f) * t).toFloat() * exp(-t * 14f)
            out[i] = ((noise * exp(-t * 12f) * 0.6f + crack * 0.5f) * 24000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }
}
