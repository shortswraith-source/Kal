package com.example.core

import android.opengl.Matrix
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
    fun set(nx: Float, ny: Float, nz: Float): Vec3 {
        x = nx; y = ny; z = nz; return this
    }
    fun set(other: Vec3): Vec3 {
        x = other.x; y = other.y; z = other.z; return this
    }
    fun add(ox: Float, oy: Float, oz: Float): Vec3 {
        x += ox; y += oy; z += oz; return this
    }
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun lengthSq(): Float = x * x + y * y + z * z
    fun normalize(): Vec3 {
        val len = length()
        if (len > 1e-6f) {
            val inv = 1f / len
            x *= inv; y *= inv; z *= inv
        }
        return this
    }
    fun distTo(other: Vec3): Float {
        val dx = x - other.x
        val dy = y - other.y
        val dz = z - other.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
    fun distXZ(ox: Float, oz: Float): Float {
        val dx = x - ox
        val dz = z - oz
        return sqrt(dx * dx + dz * dz)
    }
}

class Aabb(
    var minX: Float, var minY: Float, var minZ: Float,
    var maxX: Float, var maxY: Float, var maxZ: Float
) {
    fun centerX() = (minX + maxX) * 0.5f
    fun centerY() = (minY + maxY) * 0.5f
    fun centerZ() = (minZ + maxZ) * 0.5f
    fun sizeX() = maxX - minX
    fun sizeY() = maxY - minY
    fun sizeZ() = maxZ - minZ

    fun intersectsSphereXZ(cx: Float, cz: Float, radius: Float, minPlayerY: Float, maxPlayerY: Float): Boolean {
        if (maxPlayerY <= minY + 0.02f || minPlayerY >= maxY - 0.02f) return false
        val nearX = max(minX, min(cx, maxX))
        val nearZ = max(minZ, min(cz, maxZ))
        val dx = cx - nearX
        val dz = cz - nearZ
        return dx * dx + dz * dz < radius * radius
    }

    /** Slab ray-AABB intersection. Returns t >= 0 or -1f if missed. */
    fun rayIntersect(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        maxDist: Float,
        outNormal: Vec3? = null
    ): Float {
        var tMin = 0f
        var tMax = maxDist
        var hitAxis = -1
        var hitSign = 1f

        // X slab
        if (abs(dx) < 1e-6f) {
            if (ox < minX || ox > maxX) return -1f
        } else {
            val invD = 1f / dx
            var t1 = (minX - ox) * invD
            var t2 = (maxX - ox) * invD
            var sign = -1f
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp; sign = 1f }
            if (t1 > tMin) { tMin = t1; hitAxis = 0; hitSign = sign }
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        // Y slab
        if (abs(dy) < 1e-6f) {
            if (oy < minY || oy > maxY) return -1f
        } else {
            val invD = 1f / dy
            var t1 = (minY - oy) * invD
            var t2 = (maxY - oy) * invD
            var sign = -1f
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp; sign = 1f }
            if (t1 > tMin) { tMin = t1; hitAxis = 1; hitSign = sign }
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        // Z slab
        if (abs(dz) < 1e-6f) {
            if (oz < minZ || oz > maxZ) return -1f
        } else {
            val invD = 1f / dz
            var t1 = (minZ - oz) * invD
            var t2 = (maxZ - oz) * invD
            var sign = -1f
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp; sign = 1f }
            if (t1 > tMin) { tMin = t1; hitAxis = 2; hitSign = sign }
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        if (outNormal != null) {
            when (hitAxis) {
                0 -> outNormal.set(hitSign, 0f, 0f)
                1 -> outNormal.set(0f, hitSign, 0f)
                2 -> outNormal.set(0f, 0f, hitSign)
                else -> outNormal.set(0f, 1f, 0f)
            }
        }
        return tMin
    }
}

object Math3D {
    fun clamp(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    fun smoothApproach(current: Float, target: Float, speed: Float, dt: Float): Float {
        val alpha = 1f - kotlin.math.exp(-speed * dt)
        return current + (target - current) * alpha
    }
    fun normalizeAngleDeg(angle: Float): Float {
        var a = angle % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }
    fun degToRad(deg: Float): Float = deg * 0.0174532925f
    fun radToDeg(rad: Float): Float = rad * 57.2957795f

    /** Ray-sphere intersection returning nearest positive t <= maxDist or -1f. */
    fun raySphere(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        cx: Float, cy: Float, cz: Float,
        radius: Float,
        maxDist: Float
    ): Float {
        val mx = ox - cx
        val my = oy - cy
        val mz = oz - cz
        val b = mx * dx + my * dy + mz * dz
        val c = mx * mx + my * my + mz * mz - radius * radius
        if (c > 0f && b > 0f) return -1f
        val discr = b * b - c
        if (discr < 0f) return -1f
        var t = -b - sqrt(discr)
        if (t < 0f) t = 0f
        return if (t <= maxDist) t else -1f
    }

    fun setLookAt(
        out: FloatArray,
        eyeX: Float, eyeY: Float, eyeZ: Float,
        yawDeg: Float, pitchDeg: Float, rollDeg: Float = 0f
    ) {
        val yaw = degToRad(yawDeg)
        val pitch = degToRad(pitchDeg)
        val cosP = cos(pitch)
        val fx = sin(yaw) * cosP
        val fy = sin(pitch)
        val fz = -cos(yaw) * cosP
        val rollRad = degToRad(rollDeg)
        val rx = cos(yaw)
        val rz = sin(yaw)
        val upX = rx * sin(rollRad)
        val upY = cos(rollRad)
        val upZ = rz * sin(rollRad)
        Matrix.setLookAtM(out, 0, eyeX, eyeY, eyeZ, eyeX + fx, eyeY + fy, eyeZ + fz, upX, upY, upZ)
    }
}
