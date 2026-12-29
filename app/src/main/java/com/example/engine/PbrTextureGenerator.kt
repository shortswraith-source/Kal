package com.example.engine

import android.opengl.GLES30
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class PbrMaterial(
    val albedoTex: Int,
    val normalTex: Int,
    val roughAoTex: Int, // R=roughness, G=AO, B=metallic
    val baseR: Float = 1f,
    val baseG: Float = 1f,
    val baseB: Float = 1f,
    val metallicMult: Float = 0f,
    val roughnessMult: Float = 1f,
    val normalStrength: Float = 1.0f,
    val wetnessFactor: Float = 0.0f
)

enum class MaterialId {
    CONCRETE,
    ASPHALT,
    SAND,
    BRICK,
    METAL_ARMOR,
    WOOD_CRATE,
    SANDBAG,
    HAZARD_BARREL,
    CAMO_ALLY,
    CAMO_ENEMY,
    SKIN,
    HAIR_DARK,
    GUNMETAL,
    OPTIC_GLASS
}

class PbrTextureLibrary {
    private val materials = HashMap<MaterialId, PbrMaterial>()
    private val allTextures = ArrayList<Int>()
    var decalBloodTex: Int = 0
        private set
    var decalBulletTex: Int = 0
        private set
    var decalScorchTex: Int = 0
        private set

    fun initialize() {
        val sz = 128
        materials[MaterialId.CONCRETE] = createMaterial(sz, ::sampleConcrete, 1.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.25f, 0.25f)
        materials[MaterialId.ASPHALT] = createMaterial(sz, ::sampleAsphalt, 1.0f, 1.0f, 1.0f, 0.05f, 0.92f, 1.15f, 0.75f)
        materials[MaterialId.SAND] = createMaterial(sz, ::sampleSand, 1.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.05f, 0.08f)
        materials[MaterialId.BRICK] = createMaterial(sz, ::sampleBrick, 1.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.45f, 0.18f)
        materials[MaterialId.METAL_ARMOR] = createMaterial(sz, ::sampleArmorMetal, 1.0f, 1.0f, 1.0f, 0.78f, 0.72f, 1.10f, 0.35f)
        materials[MaterialId.WOOD_CRATE] = createMaterial(sz, ::sampleWoodCrate, 1.0f, 1.0f, 1.0f, 0.0f, 0.96f, 1.35f, 0.12f)
        materials[MaterialId.SANDBAG] = createMaterial(sz, ::sampleSandbag, 1.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.40f, 0.08f)
        materials[MaterialId.HAZARD_BARREL] = createMaterial(sz, ::sampleHazardBarrel, 1.0f, 1.0f, 1.0f, 0.55f, 0.70f, 1.15f, 0.35f)
        materials[MaterialId.CAMO_ALLY] = createMaterial(sz, ::sampleCamoAlly, 1.0f, 1.0f, 1.0f, 0.0f, 0.95f, 0.95f, 0.15f)
        materials[MaterialId.CAMO_ENEMY] = createMaterial(sz, ::sampleCamoEnemy, 1.0f, 1.0f, 1.0f, 0.0f, 0.95f, 0.95f, 0.15f)
        materials[MaterialId.SKIN] = createMaterial(64, ::sampleSkin, 1.0f, 1.0f, 1.0f, 0.0f, 0.72f, 0.45f, 0.0f)
        materials[MaterialId.HAIR_DARK] = createMaterial(64, ::sampleHair, 1.0f, 1.0f, 1.0f, 0.0f, 0.65f, 0.90f, 0.0f)
        materials[MaterialId.GUNMETAL] = createMaterial(sz, ::sampleGunmetal, 1.0f, 1.0f, 1.0f, 0.92f, 0.42f, 0.85f, 0.2f)
        materials[MaterialId.OPTIC_GLASS] = createMaterial(64, ::sampleOpticGlass, 0.4f, 0.85f, 1.0f, 0.15f, 0.12f, 0.2f, 0.0f)

        decalBloodTex = createDecalTexture(64, 0)
        decalBulletTex = createDecalTexture(64, 1)
        decalScorchTex = createDecalTexture(64, 2)
    }

    fun get(id: MaterialId): PbrMaterial = materials[id] ?: materials[MaterialId.CONCRETE]!!

    fun dispose() {
        val arr = allTextures.toIntArray()
        if (arr.isNotEmpty()) GLES30.glDeleteTextures(arr.size, arr, 0)
        allTextures.clear()
        materials.clear()
    }

    private data class PixelSample(val r: Float, val g: Float, val b: Float, val h: Float, val rough: Float, val ao: Float, val metal: Float)

    private fun createMaterial(
        size: Int,
        sampler: (Float, Float) -> PixelSample,
        baseR: Float, baseG: Float, baseB: Float,
        metallicMult: Float, roughnessMult: Float, normalStrength: Float, wetnessFactor: Float
    ): PbrMaterial {
        val albData = ByteArray(size * size * 4)
        val normData = ByteArray(size * size * 4)
        val raoData = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)

        for (y in 0 until size) {
            val v = y.toFloat() / size.toFloat()
            for (x in 0 until size) {
                val u = x.toFloat() / size.toFloat()
                val s = sampler(u, v)
                val idx = y * size + x
                heights[idx] = s.h
                val o = idx * 4
                albData[o] = toByte(s.r)
                albData[o + 1] = toByte(s.g)
                albData[o + 2] = toByte(s.b)
                albData[o + 3] = 255.toByte()
                raoData[o] = toByte(s.rough)
                raoData[o + 1] = toByte(s.ao)
                raoData[o + 2] = toByte(s.metal)
                raoData[o + 3] = 255.toByte()
            }
        }

        // Compute seamless Sobel tangent-space normal map from heightfield
        val strength = 3.2f
        for (y in 0 until size) {
            val ym = (y - 1 + size) % size
            val yp = (y + 1) % size
            for (x in 0 until size) {
                val xm = (x - 1 + size) % size
                val xp = (x + 1) % size
                val hL = heights[y * size + xm]
                val hR = heights[y * size + xp]
                val hD = heights[ym * size + x]
                val hU = heights[yp * size + x]
                val nx = (hL - hR) * strength
                val ny = (hD - hU) * strength
                val nz = 1.0f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz)
                val o = (y * size + x) * 4
                normData[o] = toByte(nx * invLen * 0.5f + 0.5f)
                normData[o + 1] = toByte(ny * invLen * 0.5f + 0.5f)
                normData[o + 2] = toByte(nz * invLen * 0.5f + 0.5f)
                normData[o + 3] = 255.toByte()
            }
        }

        val alb = uploadTexture(size, albData, true)
        val nrm = uploadTexture(size, normData, true)
        val rao = uploadTexture(size, raoData, true)
        return PbrMaterial(alb, nrm, rao, baseR, baseG, baseB, metallicMult, roughnessMult, normalStrength, wetnessFactor)
    }

    private fun uploadTexture(size: Int, bytes: ByteArray, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        val buf = ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { position(0) }
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, size, size, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        allTextures.add(id)
        return id
    }

    private fun createDecalTexture(size: Int, type: Int): Int {
        val bytes = ByteArray(size * size * 4)
        for (y in 0 until size) {
            val ny = (y.toFloat() / size.toFloat()) * 2f - 1f
            for (x in 0 until size) {
                val nx = (x.toFloat() / size.toFloat()) * 2f - 1f
                val d = sqrt(nx * nx + ny * ny)
                val n = tileNoise(x.toFloat() / size, y.toFloat() / size, 9f)
                val o = (y * size + x) * 4
                when (type) {
                    0 -> { // Dark crimson blood splatter
                        val splat = max(0f, 1f - (d * 1.15f - n * 0.42f))
                        val alpha = if (splat > 0.25f) min(1f, splat * 1.8f) else 0f
                        bytes[o] = toByte(0.32f + n * 0.14f)
                        bytes[o + 1] = toByte(0.02f)
                        bytes[o + 2] = toByte(0.02f)
                        bytes[o + 3] = toByte(alpha * 0.90f)
                    }
                    1 -> { // Bullet chip hole
                        val core = (1f - min(1f, d * 2.4f))
                        val ring = max(0f, 1f - abs(d - 0.55f) * 3.5f) * 0.55f
                        bytes[o] = toByte(0.08f + ring * 0.35f)
                        bytes[o + 1] = toByte(0.08f + ring * 0.33f)
                        bytes[o + 2] = toByte(0.08f + ring * 0.30f)
                        bytes[o + 3] = toByte(min(1f, core + ring * 0.7f) * 0.92f)
                    }
                    else -> { // Explosion scorch mark
                        val s = max(0f, 1f - d - n * 0.25f)
                        bytes[o] = toByte(0.05f + (1f - s) * 0.08f)
                        bytes[o + 1] = toByte(0.04f + (1f - s) * 0.06f)
                        bytes[o + 2] = toByte(0.04f + (1f - s) * 0.05f)
                        bytes[o + 3] = toByte(min(1f, s * 1.4f) * 0.85f)
                    }
                }
            }
        }
        return uploadTexture(size, bytes, false)
    }

    private fun toByte(v: Float): Byte = (min(1f, max(0f, v)) * 255f).toInt().toByte()

    // Seamless periodic value noise
    private fun hash(ix: Int, iy: Int, period: Int): Float {
        val x = ((ix % period) + period) % period
        val y = ((iy % period) + period) % period
        val n = sin(x * 127.1f + y * 311.7f) * 43758.5453f
        return n - kotlin.math.floor(n)
    }

    private fun tileNoise(u: Float, v: Float, freq: Float): Float {
        val p = freq.toInt().coerceAtLeast(2)
        val x = u * p
        val y = v * p
        val ix = kotlin.math.floor(x).toInt()
        val iy = kotlin.math.floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)
        val a = hash(ix, iy, p)
        val b = hash(ix + 1, iy, p)
        val c = hash(ix, iy + 1, p)
        val d = hash(ix + 1, iy + 1, p)
        return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sy
    }

    private fun fbm(u: Float, v: Float, baseFreq: Float): Float {
        var sum = 0f
        var amp = 0.5f
        var f = baseFreq
        for (i in 0 until 4) {
            sum += tileNoise(u, v, f) * amp
            f *= 2f
            amp *= 0.5f
        }
        return sum
    }

    private fun sampleConcrete(u: Float, v: Float): PixelSample {
        val n = fbm(u, v, 6f)
        val fine = tileNoise(u, v, 32f)
        val seam = if (u < 0.025f || v < 0.025f || abs(u - 0.5f) < 0.012f) 0.55f else 1f
        val base = (0.46f + n * 0.14f + fine * 0.05f) * seam
        val h = n * 0.65f + fine * 0.25f - (1f - seam) * 0.6f
        return PixelSample(base * 1.02f, base * 0.99f, base * 0.94f, h, 0.84f - fine * 0.12f, 0.65f + seam * 0.35f, 0f)
    }

    private fun sampleAsphalt(u: Float, v: Float): PixelSample {
        val n = fbm(u, v, 8f)
        val speck = tileNoise(u, v, 48f)
        val wetPatch = if (n > 0.58f) (n - 0.58f) * 2.2f else 0f
        val dark = (0.14f + n * 0.08f + speck * 0.07f) * (1f - wetPatch * 0.32f)
        val h = speck * 0.5f + n * 0.3f
        return PixelSample(dark * 0.98f, dark, dark * 1.06f, h, (0.88f - wetPatch * 0.65f).coerceIn(0.14f, 0.95f), 0.78f + n * 0.22f, wetPatch * 0.15f)
    }

    private fun sampleSand(u: Float, v: Float): PixelSample {
        val ripple = sin(u * 6.2831f * 4f + fbm(u, v, 4f) * 2.8f) * 0.5f + 0.5f
        val grit = tileNoise(u, v, 36f)
        val vCol = 0.58f + ripple * 0.10f + grit * 0.06f
        return PixelSample(vCol * 1.06f, vCol * 0.88f, vCol * 0.66f, ripple * 0.6f + grit * 0.4f, 0.92f, 0.82f + ripple * 0.18f, 0f)
    }

    private fun sampleBrick(u: Float, v: Float): PixelSample {
        val row = (v * 8f).toInt()
        val offset = if (row % 2 == 1) 0.5f else 0f
        val bx = (u * 4f + offset) % 1f
        val by = (v * 8f) % 1f
        val mortar = (bx < 0.06f || by < 0.10f)
        val n = fbm(u, v, 8f)
        return if (mortar) {
            PixelSample(0.42f, 0.39f, 0.35f, 0.1f + n * 0.15f, 0.96f, 0.42f, 0f)
        } else {
            val tone = 0.48f + tileNoise(u, v, 16f) * 0.18f
            PixelSample(tone * 1.15f, tone * 0.74f, tone * 0.56f, 0.65f + n * 0.3f, 0.86f, 0.95f, 0f)
        }
    }

    private fun sampleArmorMetal(u: Float, v: Float): PixelSample {
        val n = fbm(u, v, 8f)
        val panel = if (u < 0.03f || v < 0.03f) 0.6f else 1f
        val dx = min(abs(u - 0.1f), abs(u - 0.9f))
        val dy = min(abs(v - 0.1f), abs(v - 0.9f))
        val rivet = if (sqrt(dx * dx + dy * dy) < 0.035f) 1.0f else 0.0f
        val c = (0.31f + n * 0.10f) * panel + rivet * 0.12f
        return PixelSample(c * 0.96f, c * 1.01f, c * 1.08f, 0.5f + n * 0.2f + rivet * 0.4f - (1f - panel) * 0.4f, 0.36f + n * 0.24f, 0.7f + panel * 0.3f, 0.85f)
    }

    private fun sampleWoodCrate(u: Float, v: Float): PixelSample {
        val grain = sin((u * 26f + fbm(u, v, 4f) * 3.5f)) * 0.5f + 0.5f
        val slat = abs((v * 4f) % 1f - 0.5f)
        val frame = (u < 0.08f || u > 0.92f || v < 0.08f || v > 0.92f)
        val gap = if (!frame && slat > 0.46f) 0.5f else 1f
        val shade = (0.44f + grain * 0.11f + if (frame) 0.06f else 0f) * gap
        return PixelSample(shade * 1.15f, shade * 0.86f, shade * 0.52f, grain * 0.35f + gap * 0.45f, 0.85f, 0.55f + gap * 0.45f, 0f)
    }

    private fun sampleSandbag(u: Float, v: Float): PixelSample {
        val weave = (sin(u * 120f) * sin(v * 120f)) * 0.5f + 0.5f
        val n = fbm(u, v, 6f)
        val c = 0.50f + n * 0.12f + weave * 0.08f
        return PixelSample(c * 1.04f, c * 0.94f, c * 0.72f, weave * 0.6f + n * 0.4f, 0.96f, 0.72f + n * 0.28f, 0f)
    }

    private fun sampleHazardBarrel(u: Float, v: Float): PixelSample {
        val n = fbm(u, v, 8f)
        val band = v in 0.42f..0.58f
        val rib = abs(v - 0.25f) < 0.03f || abs(v - 0.75f) < 0.03f
        val r = if (band) 0.86f else 0.72f
        val g = if (band) 0.66f else 0.14f
        val b = if (band) 0.12f else 0.11f
        return PixelSample(r * (0.85f + n * 0.2f), g * (0.85f + n * 0.2f), b * (0.85f + n * 0.2f), if (rib) 0.95f else 0.5f + n * 0.2f, 0.38f + n * 0.35f, 0.88f, 0.55f)
    }

    private fun sampleCamoAlly(u: Float, v: Float): PixelSample {
        val n1 = fbm(u, v, 5f)
        val n2 = tileNoise(u, v, 18f)
        return when {
            n1 > 0.62f -> PixelSample(0.45f, 0.43f, 0.31f, 0.5f + n2 * 0.3f, 0.88f, 0.86f, 0f)
            n1 > 0.40f -> PixelSample(0.28f, 0.35f, 0.24f, 0.45f + n2 * 0.3f, 0.90f, 0.82f, 0f)
            else -> PixelSample(0.20f, 0.24f, 0.18f, 0.4f + n2 * 0.3f, 0.92f, 0.78f, 0f)
        }
    }

    private fun sampleCamoEnemy(u: Float, v: Float): PixelSample {
        val n1 = fbm(u, v, 5f)
        val n2 = tileNoise(u, v, 18f)
        return when {
            n1 > 0.60f -> PixelSample(0.26f, 0.24f, 0.25f, 0.5f + n2 * 0.3f, 0.86f, 0.85f, 0.08f)
            n1 > 0.38f -> PixelSample(0.18f, 0.17f, 0.19f, 0.45f + n2 * 0.3f, 0.88f, 0.80f, 0.05f)
            else -> PixelSample(0.42f, 0.16f, 0.14f, 0.42f + n2 * 0.3f, 0.84f, 0.82f, 0f)
        }
    }

    private fun sampleSkin(u: Float, v: Float): PixelSample {
        val n = fbm(u, v, 8f)
        return PixelSample(0.76f + n * 0.07f, 0.58f + n * 0.06f, 0.46f + n * 0.05f, 0.5f + n * 0.08f, 0.62f, 0.95f, 0f)
    }

    private fun sampleHair(u: Float, v: Float): PixelSample {
        val s = sin(u * 90f) * 0.5f + 0.5f
        val c = 0.09f + s * 0.06f
        return PixelSample(c * 1.1f, c * 0.9f, c * 0.75f, s, 0.56f, 0.85f, 0.05f)
    }

    private fun sampleGunmetal(u: Float, v: Float): PixelSample {
        val brush = tileNoise(u, v * 0.25f, 32f)
        val c = 0.18f + brush * 0.09f
        return PixelSample(c, c * 1.03f, c * 1.08f, 0.5f + brush * 0.25f, 0.30f + brush * 0.18f, 0.90f, 0.95f)
    }

    private fun sampleOpticGlass(u: Float, v: Float): PixelSample {
        val g = 0.15f + 0.2f * cos(u * 3.14f) * cos(v * 3.14f)
        return PixelSample(g * 0.4f, g * 1.4f, g * 1.7f, 0.5f, 0.08f, 1.0f, 0.15f)
    }
}
