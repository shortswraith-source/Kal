package com.example.engine

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.cos
import kotlin.math.sin

class GlMesh(
    val vao: Int,
    private val vbo: Int,
    private val ebo: Int,
    val indexCount: Int
) {
    fun draw() {
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
    }

    fun dispose() {
        GLES30.glDeleteBuffers(2, intArrayOf(vbo, ebo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
    }
}

class MeshLibrary {
    lateinit var box: GlMesh
        private set
    lateinit var cylinder: GlMesh
        private set
    lateinit var sphere: GlMesh
        private set
    lateinit var plane: GlMesh
        private set
    lateinit var screenQuad: GlMesh
        private set
    lateinit var billboardQuad: GlMesh
        private set
    lateinit var skyCube: GlMesh
        private set

    fun initialize() {
        box = buildBox()
        cylinder = buildCylinder(16)
        sphere = buildSphere(14, 10)
        plane = buildPlane()
        screenQuad = buildFullscreenQuad()
        billboardQuad = buildBillboardQuad()
        skyCube = buildBox()
    }

    fun dispose() {
        box.dispose()
        cylinder.dispose()
        sphere.dispose()
        plane.dispose()
        screenQuad.dispose()
        billboardQuad.dispose()
        skyCube.dispose()
    }

    private fun uploadIndexed(verts: FloatArray, indices: ShortArray): GlMesh {
        val vaoArr = IntArray(1)
        val bufs = IntArray(2)
        GLES30.glGenVertexArrays(1, vaoArr, 0)
        GLES30.glGenBuffers(2, bufs, 0)

        GLES30.glBindVertexArray(vaoArr[0])
        val vb: FloatBuffer = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(verts).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bufs[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vb, GLES30.GL_STATIC_DRAW)

        val ib: ShortBuffer = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(indices).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, bufs[1])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, ib, GLES30.GL_STATIC_DRAW)

        val stride = 8 * 4 // pos3 + norm3 + uv2
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glBindVertexArray(0)
        return GlMesh(vaoArr[0], bufs[0], bufs[1], indices.size)
    }

    private fun buildFullscreenQuad(): GlMesh {
        val verts = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)
        val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
        return upload2D(verts, idx)
    }

    private fun buildBillboardQuad(): GlMesh {
        val verts = floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f)
        val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
        return upload2D(verts, idx)
    }

    private fun upload2D(verts: FloatArray, indices: ShortArray): GlMesh {
        val vaoArr = IntArray(1)
        val bufs = IntArray(2)
        GLES30.glGenVertexArrays(1, vaoArr, 0)
        GLES30.glGenBuffers(2, bufs, 0)
        GLES30.glBindVertexArray(vaoArr[0])
        val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(verts).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bufs[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vb, GLES30.GL_STATIC_DRAW)
        val ib = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(indices).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, bufs[1])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, ib, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
        return GlMesh(vaoArr[0], bufs[0], bufs[1], indices.size)
    }

    private fun buildPlane(): GlMesh {
        val v = floatArrayOf(
            -0.5f, 0f,  0.5f,  0f, 1f, 0f,  0f, 1f,
             0.5f, 0f,  0.5f,  0f, 1f, 0f,  1f, 1f,
             0.5f, 0f, -0.5f,  0f, 1f, 0f,  1f, 0f,
            -0.5f, 0f, -0.5f,  0f, 1f, 0f,  0f, 0f
        )
        val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
        return uploadIndexed(v, idx)
    }

    private fun buildBox(): GlMesh {
        val v = floatArrayOf(
            // Front (+Z)
            -0.5f, -0.5f,  0.5f,  0f, 0f, 1f,  0f, 1f,
             0.5f, -0.5f,  0.5f,  0f, 0f, 1f,  1f, 1f,
             0.5f,  0.5f,  0.5f,  0f, 0f, 1f,  1f, 0f,
            -0.5f,  0.5f,  0.5f,  0f, 0f, 1f,  0f, 0f,
            // Back (-Z)
             0.5f, -0.5f, -0.5f,  0f, 0f, -1f,  0f, 1f,
            -0.5f, -0.5f, -0.5f,  0f, 0f, -1f,  1f, 1f,
            -0.5f,  0.5f, -0.5f,  0f, 0f, -1f,  1f, 0f,
             0.5f,  0.5f, -0.5f,  0f, 0f, -1f,  0f, 0f,
            // Right (+X)
             0.5f, -0.5f,  0.5f,  1f, 0f, 0f,  0f, 1f,
             0.5f, -0.5f, -0.5f,  1f, 0f, 0f,  1f, 1f,
             0.5f,  0.5f, -0.5f,  1f, 0f, 0f,  1f, 0f,
             0.5f,  0.5f,  0.5f,  1f, 0f, 0f,  0f, 0f,
            // Left (-X)
            -0.5f, -0.5f, -0.5f, -1f, 0f, 0f,  0f, 1f,
            -0.5f, -0.5f,  0.5f, -1f, 0f, 0f,  1f, 1f,
            -0.5f,  0.5f,  0.5f, -1f, 0f, 0f,  1f, 0f,
            -0.5f,  0.5f, -0.5f, -1f, 0f, 0f,  0f, 0f,
            // Top (+Y)
            -0.5f,  0.5f,  0.5f,  0f, 1f, 0f,  0f, 1f,
             0.5f,  0.5f,  0.5f,  0f, 1f, 0f,  1f, 1f,
             0.5f,  0.5f, -0.5f,  0f, 1f, 0f,  1f, 0f,
            -0.5f,  0.5f, -0.5f,  0f, 1f, 0f,  0f, 0f,
            // Bottom (-Y)
            -0.5f, -0.5f, -0.5f,  0f, -1f, 0f,  0f, 1f,
             0.5f, -0.5f, -0.5f,  0f, -1f, 0f,  1f, 1f,
             0.5f, -0.5f,  0.5f,  0f, -1f, 0f,  1f, 0f,
            -0.5f, -0.5f,  0.5f,  0f, -1f, 0f,  0f, 0f
        )
        val idx = ShortArray(36)
        for (f in 0 until 6) {
            val vb = (f * 4).toShort()
            val ib = f * 6
            idx[ib] = vb
            idx[ib + 1] = (vb + 1).toShort()
            idx[ib + 2] = (vb + 2).toShort()
            idx[ib + 3] = vb
            idx[ib + 4] = (vb + 2).toShort()
            idx[ib + 5] = (vb + 3).toShort()
        }
        return uploadIndexed(v, idx)
    }

    private fun buildCylinder(segments: Int): GlMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Short>()
        val twoPi = (Math.PI * 2.0).toFloat()

        // Side
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val a = u * twoPi
            val cx = cos(a)
            val cz = sin(a)
            verts.addAll(listOf(cx * 0.5f, -0.5f, cz * 0.5f, cx, 0f, cz, u, 1f))
            verts.addAll(listOf(cx * 0.5f,  0.5f, cz * 0.5f, cx, 0f, cz, u, 0f))
        }
        for (i in 0 until segments) {
            val b = (i * 2).toShort()
            idx.addAll(listOf(b, (b + 2).toShort(), (b + 1).toShort()))
            idx.addAll(listOf((b + 1).toShort(), (b + 2).toShort(), (b + 3).toShort()))
        }

        // Top cap
        val topCenter = (verts.size / 8).toShort()
        verts.addAll(listOf(0f, 0.5f, 0f, 0f, 1f, 0f, 0.5f, 0.5f))
        for (i in 0..segments) {
            val a = (i.toFloat() / segments) * twoPi
            val cx = cos(a)
            val cz = sin(a)
            verts.addAll(listOf(cx * 0.5f, 0.5f, cz * 0.5f, 0f, 1f, 0f, cx * 0.5f + 0.5f, cz * 0.5f + 0.5f))
        }
        for (i in 0 until segments) {
            idx.addAll(listOf(topCenter, (topCenter + 2 + i).toShort(), (topCenter + 1 + i).toShort()))
        }

        // Bottom cap
        val botCenter = (verts.size / 8).toShort()
        verts.addAll(listOf(0f, -0.5f, 0f, 0f, -1f, 0f, 0.5f, 0.5f))
        for (i in 0..segments) {
            val a = (i.toFloat() / segments) * twoPi
            val cx = cos(a)
            val cz = sin(a)
            verts.addAll(listOf(cx * 0.5f, -0.5f, cz * 0.5f, 0f, -1f, 0f, cx * 0.5f + 0.5f, cz * 0.5f + 0.5f))
        }
        for (i in 0 until segments) {
            idx.addAll(listOf(botCenter, (botCenter + 1 + i).toShort(), (botCenter + 2 + i).toShort()))
        }
        return uploadIndexed(verts.toFloatArray(), idx.toShortArray())
    }

    private fun buildSphere(slices: Int, stacks: Int): GlMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Short>()
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks
            val phi = v * Math.PI.toFloat()
            val y = cos(phi)
            val r = sin(phi)
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = u * (Math.PI * 2.0).toFloat()
                val x = r * cos(theta)
                val z = r * sin(theta)
                verts.addAll(listOf(x * 0.5f, y * 0.5f, z * 0.5f, x, y, z, u, v))
            }
        }
        val stride = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = (st * stride + sl).toShort()
                val b = (a + 1).toShort()
                val c = (a + stride).toShort()
                val d = (c + 1).toShort()
                idx.addAll(listOf(a, c, b, b, c, d))
            }
        }
        return uploadIndexed(verts.toFloatArray(), idx.toShortArray())
    }
}
