package com.example.engine

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.core.HudSnapshot
import com.example.core.Math3D
import com.example.core.OpticAttachment
import com.example.core.SoldierGender
import com.example.core.WeaponId
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class FpsRenderer(
    val sim: GameSimulation,
    private val onHudUpdate: (HudSnapshot) -> Unit
) : GLSurfaceView.Renderer {

    private val textures = PbrTextureLibrary()
    private val meshes = MeshLibrary()

    // Shader programs
    private var pbrProg = 0
    private var shadowProg = 0
    private var waterProg = 0
    private var skyProg = 0
    private var particleProg = 0
    private var decalProg = 0
    private var brightProg = 0
    private var blurProg = 0
    private var postProg = 0

    // Framebuffers
    private var viewW = 1280
    private var viewH = 720
    private var currentScale = 0.92f
    private var sceneFbo = 0
    private var sceneTex = 0
    private var sceneDepth = 0
    private var sceneW = 0
    private var sceneH = 0

    private var bloomFboA = 0
    private var bloomTexA = 0
    private var bloomFboB = 0
    private var bloomTexB = 0
    private var bloomW = 0
    private var bloomH = 0

    private var reflectFbo = 0
    private var reflectTex = 0
    private var reflectDepth = 0
    private var reflectW = 0
    private var reflectH = 0

    private var shadowFbo = 0
    private var shadowTex = 0
    private var shadowSize = 0
    private var shadowsSupported = false
    private var reflectSupported = false
    private var postSupported = false

    // Cached matrices (zero per-frame allocations)
    private val projMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)
    private val viewNoTrans = FloatArray(16)
    private val viewProjNoTrans = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val lightViewMat = FloatArray(16)
    private val lightProjMat = FloatArray(16)
    private val lightVPMat = FloatArray(16)
    private val lightMVPMat = FloatArray(16)
    private val weaponViewProj = FloatArray(16)
    private val weaponProj = FloatArray(16)

    // Dynamic point lights scratch buffers
    private val plPosRange = FloatArray(6 * 4)
    private val plColorInt = FloatArray(6 * 4)

    // Timing & FPS lock telemetry
    private var lastFrameNs = System.nanoTime()
    private var hudAccumSec = 0f
    private var fpsAccumSec = 0f
    private var fpsFrames = 0
    private var currentFps = 60
    private var smoothedFrameMs = 16.6f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        textures.initialize()
        meshes.initialize()

        pbrProg = Shaders.compileProgram(Shaders.PBR_VERT, Shaders.PBR_FRAG, "pbr")
        shadowProg = Shaders.compileProgram(Shaders.SHADOW_VERT, Shaders.SHADOW_FRAG, "shadow")
        waterProg = Shaders.compileProgram(Shaders.WATER_VERT, Shaders.WATER_FRAG, "water")
        skyProg = Shaders.compileProgram(Shaders.SKY_VERT, Shaders.SKY_FRAG, "sky")
        particleProg = Shaders.compileProgram(Shaders.PARTICLE_VERT, Shaders.PARTICLE_FRAG, "particle")
        decalProg = Shaders.compileProgram(Shaders.DECAL_VERT, Shaders.DECAL_FRAG, "decal")
        brightProg = Shaders.compileProgram(Shaders.QUAD_VERT, Shaders.BRIGHT_FRAG, "bright")
        blurProg = Shaders.compileProgram(Shaders.QUAD_VERT, Shaders.BLUR_FRAG, "blur")
        postProg = Shaders.compileProgram(Shaders.QUAD_VERT, Shaders.POST_FRAG, "post")

        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = max(width, 320)
        viewH = max(height, 240)
        currentScale = sim.settings.quality.renderScale
        rebuildFbos()
    }

    private fun rebuildFbos() {
        deleteFbos()

        // 1. Main scaled scene FBO (for dynamic resolution scaling + bloom + ACES post-process)
        sceneW = max(320, (viewW * currentScale).toInt())
        sceneH = max(200, (viewH * currentScale).toInt())
        val sc = createColorDepthFbo(sceneW, sceneH)
        if (sc != null && postProg != 0) {
            sceneFbo = sc[0]; sceneTex = sc[1]; sceneDepth = sc[2]
            postSupported = true
        } else {
            postSupported = false
        }

        // 2. Bloom half-quarter ping-pong FBOs
        bloomW = max(128, sceneW / 3)
        bloomH = max(96, sceneH / 3)
        val ba = createColorOnlyFbo(bloomW, bloomH)
        val bb = createColorOnlyFbo(bloomW, bloomH)
        if (ba != null && bb != null) {
            bloomFboA = ba[0]; bloomTexA = ba[1]
            bloomFboB = bb[0]; bloomTexB = bb[1]
        }

        // 3. Planar Reflection Mirror FBO (half res for fast locked 60 FPS)
        reflectW = max(256, viewW / 2)
        reflectH = max(144, viewH / 2)
        val rf = createColorDepthFbo(reflectW, reflectH)
        if (rf != null) {
            reflectFbo = rf[0]; reflectTex = rf[1]; reflectDepth = rf[2]
            reflectSupported = true
        } else {
            reflectSupported = false
        }

        // 4. Shadow Depth Map FBO
        shadowSize = sim.settings.quality.shadowSize
        val sh = createShadowFbo(shadowSize)
        if (sh != null) {
            shadowFbo = sh[0]; shadowTex = sh[1]
            shadowsSupported = true
        } else {
            shadowsSupported = false
        }
    }

    private fun deleteFbos() {
        if (sceneFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(sceneFbo), 0)
        if (sceneTex != 0) GLES30.glDeleteTextures(1, intArrayOf(sceneTex), 0)
        if (sceneDepth != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(sceneDepth), 0)
        sceneFbo = 0; sceneTex = 0; sceneDepth = 0

        if (bloomFboA != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(bloomFboA), 0)
        if (bloomTexA != 0) GLES30.glDeleteTextures(1, intArrayOf(bloomTexA), 0)
        if (bloomFboB != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(bloomFboB), 0)
        if (bloomTexB != 0) GLES30.glDeleteTextures(1, intArrayOf(bloomTexB), 0)
        bloomFboA = 0; bloomTexA = 0; bloomFboB = 0; bloomTexB = 0

        if (reflectFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(reflectFbo), 0)
        if (reflectTex != 0) GLES30.glDeleteTextures(1, intArrayOf(reflectTex), 0)
        if (reflectDepth != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(reflectDepth), 0)
        reflectFbo = 0; reflectTex = 0; reflectDepth = 0

        if (shadowFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
        if (shadowTex != 0) GLES30.glDeleteTextures(1, intArrayOf(shadowTex), 0)
        shadowFbo = 0; shadowTex = 0
    }

    private fun createColorDepthFbo(w: Int, h: Int): IntArray? {
        val fbo = IntArray(1)
        val tex = IntArray(1)
        val rbo = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glGenRenderbuffers(1, rbo, 0)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rbo[0])
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[0], 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, rbo[0])

        val ok = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return if (ok) intArrayOf(fbo[0], tex[0], rbo[0]) else null
    }

    private fun createColorOnlyFbo(w: Int, h: Int): IntArray? {
        val fbo = IntArray(1)
        val tex = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[0], 0)
        val ok = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return if (ok) intArrayOf(fbo[0], tex[0]) else null
    }

    private fun createShadowFbo(size: Int): IntArray? {
        val fbo = IntArray(1)
        val tex = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, size, size, 0, GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, tex[0], 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        val ok = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return if (ok) intArrayOf(fbo[0], tex[0]) else null
    }

    override fun onDrawFrame(gl: GL10?) {
        val frameStartNs = System.nanoTime()
        val dt = ((frameStartNs - lastFrameNs) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastFrameNs = frameStartNs

        // Step 60Hz game physics & AI simulation
        sim.step(dt)

        // Dynamic resolution target check
        val targetScale = sim.settings.quality.renderScale
        if (kotlin.math.abs(targetScale - currentScale) > 0.05f && sceneFbo != 0) {
            currentScale = targetScale
            rebuildFbos()
        }

        val useShadows = shadowsSupported && sim.settings.shadowsEnabled
        val useReflect = reflectSupported && sim.settings.reflectionsEnabled
        val useBloom = postSupported && bloomFboA != 0 && sim.settings.bloomEnabled

        // Gather active dynamic point lights (muzzle flash, explosion, bunker lamps, burning wreck)
        val numLights = packPointLights()

        // 1. Directional Shadow Depth Map Pass
        val sd = sim.weather.sunDir
        val sdLen = sqrt(sd[0] * sd[0] + sd[1] * sd[1] + sd[2] * sd[2]).coerceAtLeast(0.001f)
        val sunNx = sd[0] / sdLen; val sunNy = sd[1] / sdLen; val sunNz = sd[2] / sdLen
        Matrix.setLookAtM(lightViewMat, 0, sunNx * 42f, sunNy * 42f + 8f, sunNz * 42f - 4f, 0f, 0f, -4f, 0f, 1f, 0f)
        Matrix.orthoM(lightProjMat, 0, -34f, 34f, -34f, 34f, 4f, 110f)
        Matrix.multiplyMM(lightVPMat, 0, lightProjMat, 0, lightViewMat, 0)

        if (useShadows && shadowProg != 0) {
            renderShadowPass()
        }

        val camX = sim.getCameraX()
        val camY = sim.getCameraY()
        val camZ = sim.getCameraZ()
        val aspect = viewW.toFloat() / viewH.toFloat()
        Matrix.perspectiveM(projMat, 0, sim.currentFov, aspect, 0.1f, 220f)
        val roll = -sim.leanBlend * 6.5f
        Math3D.setLookAt(viewMat, camX, camY, camZ, sim.yawDeg + sim.recoilYaw, sim.pitchDeg + sim.recoilPitch, roll)
        Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

        // 2. Planar Reflection Mirror Pass across courtyard puddle plane (y = 0.03f)
        if (useReflect && reflectFbo != 0) {
            val mirY = 0.06f - camY
            val reflView = FloatArray(16)
            val reflVP = FloatArray(16)
            Math3D.setLookAt(reflView, camX, mirY, camZ, sim.yawDeg + sim.recoilYaw, -(sim.pitchDeg + sim.recoilPitch), -roll)
            Matrix.multiplyMM(reflVP, 0, projMat, 0, reflView, 0)

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, reflectFbo)
            GLES30.glViewport(0, 0, reflectW, reflectH)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
            renderSky(reflView, projMat, sunNx, sunNy, sunNz)
            renderWorldPbr(reflVP, camX, mirY, camZ, sunNx, sunNy, sunNz, numLights, false, false)
            renderApcTurret(reflVP)
            renderPatrolHelicopter(reflVP)
            renderSoldiers(reflVP)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }

        // 3. Main Scaled PBR Scene Pass
        if (postSupported && sceneFbo != 0) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)
            GLES30.glViewport(0, 0, sceneW, sceneH)
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewW, viewH)
        }
        GLES30.glClearColor(sim.weather.fogColor[0], sim.weather.fogColor[1], sim.weather.fogColor[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        renderSky(viewMat, projMat, sunNx, sunNy, sunNz)
        renderWorldPbr(viewProjMat, camX, camY, camZ, sunNx, sunNy, sunNz, numLights, useShadows, true)
        renderApcTurret(viewProjMat)
        renderPatrolHelicopter(viewProjMat)
        renderDecals(viewProjMat)
        renderPuddles(viewProjMat, camX, camY, camZ, sunNx, sunNy, sunNz, useReflect)
        renderSoldiers(viewProjMat)
        renderGrenades(viewProjMat)
        renderObjectiveBeacon(viewProjMat)
        renderVolumetricsAndParticles(viewProjMat, camX, camY, camZ, sunNx, sunNy, sunNz)

        // First-Person Weapon Viewmodel (drawn cleanly over scene depth cleared so it never clips walls!)
        if (sim.health > 0f) {
            val isScoped = sim.activeWeapon.isSniper && sim.adsBlend > 0.65f
            if (!isScoped) {
                GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
                renderFirstPersonWeapon(aspect, sunNx, sunNy, sunNz, numLights)
            }
        }

        // 4. Emissive Bloom Extract & Separable Blur + Final ACES Color-Graded Composite
        if (postSupported && sceneFbo != 0) {
            if (useBloom) {
                renderBloomPasses()
            }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewW, viewH)
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glUseProgram(postProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(postProg, "uSceneTex"), 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (useBloom) bloomTexA else sceneTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(postProg, "uBloomTex"), 1)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(postProg, "uExposure"), sim.weather.exposure)
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(postProg, "uGradeTint"), 1, sim.weather.gradeTint, 0)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(postProg, "uBloomStrength"), if (useBloom) 0.58f else 0.0f)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(postProg, "uMotionBlur"), sim.motionBlurAmt)
            val lowHpPulse = if (sim.health < 35f) (1f - sim.health / 35f) * (0.55f + 0.45f * sin(sim.timeSec * 6.5f)) else 0f
            GLES30.glUniform1f(GLES30.glGetUniformLocation(postProg, "uDamagePulse"), max(sim.damageFlashAlpha, lowHpPulse))
            GLES30.glUniform1f(GLES30.glGetUniformLocation(postProg, "uHitAberration"), sim.hitAberration)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(postProg, "uSniperScope"), if (sim.activeWeapon.isSniper && sim.adsBlend > 0.65f) 1f else 0f)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(postProg, "uTime"), sim.timeSec)
            meshes.screenQuad.draw()
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        }

        // FPS telemetry & throttled HUD snapshot push (~22 Hz so Compose stays butter smooth!)
        fpsFrames++
        fpsAccumSec += dt
        if (fpsAccumSec >= 0.45f) {
            currentFps = (fpsFrames / fpsAccumSec).toInt().coerceIn(1, 120)
            fpsFrames = 0
            fpsAccumSec = 0f
        }
        hudAccumSec += dt
        if (hudAccumSec >= 0.045f) {
            hudAccumSec = 0f
            onHudUpdate(sim.buildHudSnapshot(currentFps, currentScale))
        }

        // Stable 60 FPS lock frame pacing
        val frameMs = (System.nanoTime() - frameStartNs) / 1_000_000f
        smoothedFrameMs = smoothedFrameMs * 0.85f + frameMs * 0.15f
        if (sim.settings.lock60Fps) {
            val targetNs = 16_666_666L
            val elapsedNs = System.nanoTime() - frameStartNs
            val remainNs = targetNs - elapsedNs
            if (remainNs > 1_200_000L) {
                try {
                    Thread.sleep(remainNs / 1_000_000L, (remainNs % 1_000_000L).toInt())
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun packPointLights(): Int {
        var idx = 0
        // Dynamic flashes first (highest priority: muzzle flash, explosions!)
        for (f in sim.flashes) {
            if (idx >= 6) break
            val fade = (f.life / f.maxLife).coerceIn(0f, 1f)
            plPosRange[idx * 4] = f.x
            plPosRange[idx * 4 + 1] = f.y
            plPosRange[idx * 4 + 2] = f.z
            plPosRange[idx * 4 + 3] = f.range
            plColorInt[idx * 4] = f.r
            plColorInt[idx * 4 + 1] = f.g
            plColorInt[idx * 4 + 2] = f.b
            plColorInt[idx * 4 + 3] = f.intensity * fade
            idx++
        }
        // Static world lights (bunker overhead lamps, burning wreck, floodlight poles)
        for (l in sim.world.staticLights) {
            if (idx >= 6) break
            val flick = if (l.flicker) (0.78f + 0.22f * sin(sim.timeSec * 14f + l.x)) else 1.0f
            plPosRange[idx * 4] = l.x
            plPosRange[idx * 4 + 1] = l.y
            plPosRange[idx * 4 + 2] = l.z
            plPosRange[idx * 4 + 3] = l.range
            plColorInt[idx * 4] = l.r
            plColorInt[idx * 4 + 1] = l.g
            plColorInt[idx * 4 + 2] = l.b
            plColorInt[idx * 4 + 3] = l.intensity * flick * (if (sim.weather.isNight) 1.55f else 1.0f)
            idx++
        }
        return idx
    }

    private fun renderShadowPass() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, shadowSize, shadowSize)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glUseProgram(shadowProg)
        val uMvp = GLES30.glGetUniformLocation(shadowProg, "uLightMVP")
        GLES30.glCullFace(GLES30.GL_FRONT)
        for (b in sim.world.blocks) {
            if (!b.alive || !b.castsShadow) continue
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, b.x, b.y, b.z)
            if (b.rotY != 0f) Matrix.rotateM(modelMat, 0, b.rotY, 0f, 1f, 0f)
            Matrix.scaleM(modelMat, 0, b.sx, b.sy, b.sz)
            Matrix.multiplyMM(lightMVPMat, 0, lightVPMat, 0, modelMat, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, lightMVPMat, 0)
            drawShape(b.shape)
        }
        // Soldiers cast real-time shadows too!
        for (s in sim.soldiers) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, s.x, s.y + 0.9f, s.z)
            Matrix.scaleM(modelMat, 0, 0.55f, 1.75f, 0.35f)
            Matrix.multiplyMM(lightMVPMat, 0, lightVPMat, 0, modelMat, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, lightMVPMat, 0)
            meshes.box.draw()
        }
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun renderSky(vMat: FloatArray, pMat: FloatArray, sunNx: Float, sunNy: Float, sunNz: Float) {
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(skyProg)
        System.arraycopy(vMat, 0, viewNoTrans, 0, 16)
        viewNoTrans[12] = 0f; viewNoTrans[13] = 0f; viewNoTrans[14] = 0f
        Matrix.multiplyMM(viewProjNoTrans, 0, pMat, 0, viewNoTrans, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(skyProg, "uViewProjNoTrans"), 1, false, viewProjNoTrans, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uSunDir"), sunNx, sunNy, sunNz)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(skyProg, "uSunColor"), 1, sim.weather.sunColor, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(skyProg, "uSkyTop"), 1, sim.weather.skyTop, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(skyProg, "uSkyHorizon"), 1, sim.weather.skyHorizon, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProg, "uTime"), sim.timeSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProg, "uIsNight"), if (sim.weather.isNight) 1f else 0f)
        meshes.skyCube.draw()
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
    }

    private fun bindPbrUniforms(vpMat: FloatArray, camX: Float, camY: Float, camZ: Float, sunNx: Float, sunNy: Float, sunNz: Float, numLights: Int, useShadows: Boolean) {
        GLES30.glUseProgram(pbrProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uViewProj"), 1, false, vpMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uLightVP"), 1, false, lightVPMat, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uCamPos"), camX, camY, camZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uSunDir"), sunNx, sunNy, sunNz)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(pbrProg, "uSunColor"), 1, sim.weather.sunColor, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uSunIntensity"), sim.weather.sunIntensity)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(pbrProg, "uAmbientColor"), 1, sim.weather.ambientColor, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uAmbientStrength"), sim.weather.ambientStrength)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(pbrProg, "uFogColor"), 1, sim.weather.fogColor, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uFogDensity"), sim.weather.fogDensity)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(pbrProg, "uSkyTop"), 1, sim.weather.skyTop, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(pbrProg, "uSkyHorizon"), 1, sim.weather.skyHorizon, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uShadowsEnabled"), if (useShadows) 1 else 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uNumPointLights"), numLights)
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(pbrProg, "uPointLightPosRange"), 6, plPosRange, 0)
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(pbrProg, "uPointLightColorInt"), 6, plColorInt, 0)

        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uAlbedoMap"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uNormalMap"), 1)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uRoughAoMap"), 2)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uShadowMap"), 3)
        if (useShadows && shadowTex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        }
    }

    private fun drawPbrPart(
        mat: PbrMaterial,
        shape: ShapeKind,
        uvX: Float = 1f, uvY: Float = 1f,
        r: Float = 1f, g: Float = 1f, b: Float = 1f,
        emR: Float = 0f, emG: Float = 0f, emB: Float = 0f,
        wetness: Float = -1f
    ) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, mat.albedoTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, mat.normalTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, mat.roughAoTex)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uModel"), 1, false, modelMat, 0)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(pbrProg, "uUvScale"), uvX, uvY)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), mat.baseR * r, mat.baseG * g, mat.baseB * b)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), emR, emG, emB)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallicMult"), mat.metallicMult)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughnessMult"), mat.roughnessMult)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uNormalStrength"), mat.normalStrength)
        val wVal = if (wetness >= 0f) wetness else mat.wetnessFactor * (0.28f + sim.weather.rainAmount * 0.72f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uWetness"), wVal)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uAlpha"), 1.0f)
        drawShape(shape)
    }

    private fun renderWorldPbr(vpMat: FloatArray, camX: Float, camY: Float, camZ: Float, sunNx: Float, sunNy: Float, sunNz: Float, numLights: Int, useShadows: Boolean, drawSkyGround: Boolean) {
        bindPbrUniforms(vpMat, camX, camY, camZ, sunNx, sunNy, sunNz, numLights, useShadows)
        for (b in sim.world.blocks) {
            if (!b.alive) continue
            if (!drawSkyGround && !b.castsShadow && b.y < 0f) continue
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, b.x, b.y, b.z)
            if (b.rotY != 0f) Matrix.rotateM(modelMat, 0, b.rotY, 0f, 1f, 0f)
            Matrix.scaleM(modelMat, 0, b.sx, b.sy, b.sz)
            drawPbrPart(textures.get(b.material), b.shape, b.uvScaleX, b.uvScaleY, b.tintR, b.tintG, b.tintB, b.emissiveR, b.emissiveG, b.emissiveB)
        }
    }

    private fun renderPuddles(vpMat: FloatArray, camX: Float, camY: Float, camZ: Float, sunNx: Float, sunNy: Float, sunNz: Float, hasReflect: Boolean) {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(waterProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(waterProg, "uViewProj"), 1, false, vpMat, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterProg, "uCamPos"), camX, camY, camZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterProg, "uSunDir"), sunNx, sunNy, sunNz)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(waterProg, "uSunColor"), 1, sim.weather.sunColor, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(waterProg, "uFogColor"), 1, sim.weather.fogColor, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(waterProg, "uFogDensity"), sim.weather.fogDensity)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(waterProg, "uTime"), sim.timeSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(waterProg, "uRain"), sim.weather.rainAmount)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(waterProg, "uHasReflection"), if (hasReflect) 1 else 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(waterProg, "uSkyHorizon"), 1, sim.weather.skyHorizon, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(waterProg, "uSkyTop"), 1, sim.weather.skyTop, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, reflectTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(waterProg, "uReflectTex"), 0)

        for (p in sim.world.puddles) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
            Matrix.scaleM(modelMat, 0, p.sx, 1f, p.sz)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(waterProg, "uModel"), 1, false, modelMat, 0)
            meshes.plane.draw()
        }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun renderDecals(vpMat: FloatArray) {
        if (sim.decals.isEmpty()) return
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(decalProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(decalProg, "uViewProj"), 1, false, vpMat, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(decalProg, "uTex"), 0)
        for (d in sim.decals) {
            val tex = when (d.type) {
                0 -> textures.decalBloodTex
                1 -> textures.decalBulletTex
                else -> textures.decalScorchTex
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, d.x, d.y, d.z)
            if (d.ny < 0.5f) {
                if (kotlin.math.abs(d.nx) > 0.5f) Matrix.rotateM(modelMat, 0, if (d.nx > 0f) -90f else 90f, 0f, 0f, 1f)
                else Matrix.rotateM(modelMat, 0, if (d.nz > 0f) 90f else -90f, 1f, 0f, 0f)
            }
            Matrix.scaleM(modelMat, 0, d.size, 1f, d.size)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(decalProg, "uModel"), 1, false, modelMat, 0)
            GLES30.glUniform4f(GLES30.glGetUniformLocation(decalProg, "uTint"), 1f, 1f, 1f, 1f)
            meshes.plane.draw()
        }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /** Renders articulated Male & Female soldiers with tactical plate carriers, helmets, ponytail hair (female ops), rifles, lean & ragdoll physics! */
    private fun renderSoldiers(vpMat: FloatArray) {
        GLES30.glUseProgram(pbrProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uViewProj"), 1, false, vpMat, 0)
        val armorMat = textures.get(MaterialId.GUNMETAL)
        val skinMat = textures.get(MaterialId.SKIN)
        val hairMat = textures.get(MaterialId.HAIR_DARK)
        val visorMat = textures.get(MaterialId.OPTIC_GLASS)

        for (s in sim.soldiers) {
            val camoMat = textures.get(if (s.isEnemy) MaterialId.CAMO_ENEMY else MaterialId.CAMO_ALLY)
            val isFemale = s.gender == SoldierGender.FEMALE
            val shoulderW = if (isFemale) 0.44f else 0.52f
            val torsoW = if (isFemale) 0.34f else 0.42f
            val swing = if (s.alive) sin(s.walkPhase) * 26f else 0f
            val crouchDrop = s.crouchBlend * 0.36f
            val baseYaw = -s.yawDeg

            fun transformPart(ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, rotX: Float = 0f, rotZ: Float = 0f) {
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, s.x, s.y + 0.08f, s.z)
                Matrix.rotateM(modelMat, 0, baseYaw, 0f, 1f, 0f)
                if (!s.alive) {
                    Matrix.translateM(modelMat, 0, 0f, 0.25f, 0f)
                    Matrix.rotateM(modelMat, 0, s.ragdollPitch, 1f, 0f, 0f)
                    Matrix.rotateM(modelMat, 0, s.ragdollRoll, 0f, 0f, 1f)
                } else {
                    Matrix.rotateM(modelMat, 0, -s.leanAmount * 14f, 0f, 0f, 1f)
                    if (s.hitFlinch > 0f) Matrix.rotateM(modelMat, 0, s.hitFlinch * 14f, 1f, 0f, 0f)
                }
                Matrix.translateM(modelMat, 0, ox, oy - crouchDrop * (if (oy > 0.5f) 1f else 0.2f), oz)
                if (rotX != 0f) Matrix.rotateM(modelMat, 0, rotX, 1f, 0f, 0f)
                if (rotZ != 0f) Matrix.rotateM(modelMat, 0, rotZ, 0f, 0f, 1f)
                Matrix.scaleM(modelMat, 0, sx, sy, sz)
            }

            // Legs + Tactical Boots
            transformPart(-0.12f, 0.42f, 0f, 0.16f, 0.72f, 0.17f, rotX = swing)
            drawPbrPart(camoMat, ShapeKind.BOX)
            transformPart(0.12f, 0.42f, 0f, 0.16f, 0.72f, 0.17f, rotX = -swing)
            drawPbrPart(camoMat, ShapeKind.BOX)
            transformPart(-0.12f, 0.08f, -0.04f, 0.15f, 0.14f, 0.24f, rotX = swing * 0.6f)
            drawPbrPart(armorMat, ShapeKind.BOX, r = 0.4f, g = 0.4f, b = 0.4f)
            transformPart(0.12f, 0.08f, -0.04f, 0.15f, 0.14f, 0.24f, rotX = -swing * 0.6f)
            drawPbrPart(armorMat, ShapeKind.BOX, r = 0.4f, g = 0.4f, b = 0.4f)

            // Torso & Ballistic Plate Carrier Vest + Back Pack & Comms Antenna
            transformPart(0f, 1.06f, 0f, torsoW, 0.58f, 0.25f)
            drawPbrPart(camoMat, ShapeKind.BOX)
            transformPart(0f, 1.10f, -0.02f, torsoW + 0.04f, 0.40f, 0.29f)
            drawPbrPart(armorMat, ShapeKind.BOX, r = if (s.isEnemy) 0.55f else 0.75f, g = if (s.isEnemy) 0.38f else 0.78f, b = if (s.isEnemy) 0.38f else 0.62f)
            // Tactical backpack & radio whip antenna
            transformPart(0f, 1.08f, 0.19f, torsoW * 0.76f, 0.36f, 0.14f)
            drawPbrPart(camoMat, ShapeKind.BOX, r = 0.72f, g = 0.72f, b = 0.68f)
            if (!isFemale || !s.isEnemy) {
                transformPart(torsoW * 0.32f, 1.48f, 0.22f, 0.025f, 0.52f, 0.025f)
                drawPbrPart(armorMat, ShapeKind.CYLINDER)
            }

            // Shoulders, Pauldrons & Arms
            transformPart(-shoulderW * 0.54f, 1.32f, -0.02f, 0.15f, 0.12f, 0.18f)
            drawPbrPart(armorMat, ShapeKind.BOX, r = if (s.isEnemy) 0.45f else 0.65f, g = 0.45f, b = 0.42f)
            transformPart(shoulderW * 0.54f, 1.32f, -0.02f, 0.15f, 0.12f, 0.18f)
            drawPbrPart(armorMat, ShapeKind.BOX, r = if (s.isEnemy) 0.45f else 0.65f, g = 0.45f, b = 0.42f)
            transformPart(-shoulderW * 0.52f, 1.18f, -0.08f, 0.13f, 0.48f, 0.13f, rotX = -32f)
            drawPbrPart(camoMat, ShapeKind.BOX)
            transformPart(shoulderW * 0.52f, 1.18f, -0.10f, 0.13f, 0.48f, 0.13f, rotX = -46f)
            drawPbrPart(camoMat, ShapeKind.BOX)

            // Head (Realistic Skin Sphere) + Eyes/Tactical Goggles + Ballistic Helmet + Female Ponytail!
            transformPart(0f, 1.54f, 0f, 0.25f, 0.27f, 0.26f)
            drawPbrPart(skinMat, ShapeKind.SPHERE)
            // Ballistic Helmet
            transformPart(0f, 1.62f, 0.01f, 0.30f, 0.20f, 0.31f)
            drawPbrPart(armorMat, ShapeKind.SPHERE, r = if (s.isEnemy) 0.42f else 0.65f, g = if (s.isEnemy) 0.35f else 0.72f, b = if (s.isEnemy) 0.35f else 0.56f)
            // Glowing Hostile/Ally Tactical Visor Strip (subtle readable silhouette in fog/night!)
            transformPart(0f, 1.55f, -0.125f, 0.17f, 0.055f, 0.04f)
            if (s.isEnemy) {
                drawPbrPart(visorMat, ShapeKind.BOX, emR = 1.6f, emG = 0.22f, emB = 0.16f)
            } else {
                drawPbrPart(visorMat, ShapeKind.BOX, emR = 0.22f, emG = 1.15f, emB = 1.4f)
            }
            // Female Operator Tied-Back Hair Ponytail
            if (isFemale) {
                transformPart(0f, 1.48f, 0.18f, 0.10f, 0.28f, 0.10f, rotX = 24f)
                drawPbrPart(hairMat, ShapeKind.SPHERE)
                transformPart(0f, 1.33f, 0.23f, 0.08f, 0.20f, 0.08f, rotX = 14f)
                drawPbrPart(hairMat, ShapeKind.CYLINDER)
            }

            // Soldier Firearm
            transformPart(shoulderW * 0.34f, 1.16f, -0.36f, 0.07f, 0.10f, if (s.weapon.isSniper) 0.96f else 0.68f)
            drawPbrPart(armorMat, ShapeKind.BOX)
            if (s.muzzleFlash > 0.1f) {
                transformPart(shoulderW * 0.34f, 1.16f, -0.78f, 0.28f, 0.28f, 0.28f)
                drawPbrPart(visorMat, ShapeKind.SPHERE, emR = 3.2f, emG = 2.0f, emB = 0.6f)
            }
        }
    }

    private fun renderGrenades(vpMat: FloatArray) {
        if (sim.grenades.isEmpty()) return
        GLES30.glUseProgram(pbrProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uViewProj"), 1, false, vpMat, 0)
        val gm = textures.get(MaterialId.CAMO_ALLY)
        for (g in sim.grenades) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, g.x, g.y, g.z)
            Matrix.scaleM(modelMat, 0, 0.16f, 0.20f, 0.16f)
            val blink = if (sin(sim.timeSec * 22f) > 0f) 1.8f else 0.2f
            drawPbrPart(gm, ShapeKind.SPHERE, emR = blink, emG = blink * 0.15f, emB = 0.05f)
        }
    }

    private fun renderApcTurret(vpMat: FloatArray) {
        GLES30.glUseProgram(pbrProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uViewProj"), 1, false, vpMat, 0)
        val gunMat = textures.get(MaterialId.GUNMETAL)
        val armorMat = textures.get(MaterialId.METAL_ARMOR)
        val opticMat = textures.get(MaterialId.OPTIC_GLASS)
        val ax = sim.world.apcX
        val az = sim.world.apcZ
        val yaw = sim.world.apcTurretYaw

        fun tPart(ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, ax, 2.66f, az - 0.1f)
            Matrix.rotateM(modelMat, 0, yaw, 0f, 1f, 0f)
            Matrix.translateM(modelMat, 0, ox, oy, oz)
            Matrix.scaleM(modelMat, 0, sx, sy, sz)
        }

        // Main armored turret housing
        tPart(0f, 0f, 0f, 1.56f, 0.56f, 1.72f)
        drawPbrPart(armorMat, ShapeKind.BOX, r = 0.72f, g = 0.72f, b = 0.62f)
        // Autocannon barrel + muzzle brake
        tPart(-0.14f, 0.04f, 1.55f, 0.17f, 0.17f, 2.75f)
        drawPbrPart(gunMat, ShapeKind.BOX)
        tPart(-0.14f, 0.04f, 2.95f, 0.25f, 0.24f, 0.28f)
        drawPbrPart(gunMat, ShapeKind.BOX, r = 0.35f, g = 0.35f, b = 0.38f)
        // Coaxial machine gun & glowing thermal optics sensor
        tPart(0.32f, 0.06f, 0.92f, 0.09f, 0.09f, 0.85f)
        drawPbrPart(gunMat, ShapeKind.BOX)
        tPart(0.45f, 0.36f, 0.22f, 0.36f, 0.24f, 0.32f)
        drawPbrPart(opticMat, ShapeKind.BOX, emR = 1.6f, emG = 0.35f, emB = 0.12f)
    }

    private fun renderPatrolHelicopter(vpMat: FloatArray) {
        GLES30.glUseProgram(pbrProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uViewProj"), 1, false, vpMat, 0)
        val armorMat = textures.get(MaterialId.METAL_ARMOR)
        val gunMat = textures.get(MaterialId.GUNMETAL)
        val glassMat = textures.get(MaterialId.OPTIC_GLASS)

        val orbitAng = sim.timeSec * 0.24f
        val hx = cos(orbitAng) * 28f
        val hz = -8f + sin(orbitAng) * 22f
        val hy = 18.5f + sin(sim.timeSec * 1.1f) * 1.1f
        val heading = Math3D.radToDeg(orbitAng) + 180f

        fun hPart(ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, rotY: Float = 0f, rotX: Float = 0f) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, hx, hy, hz)
            Matrix.rotateM(modelMat, 0, -heading, 0f, 1f, 0f)
            Matrix.rotateM(modelMat, 0, 10f, 0f, 0f, 1f) // dynamic banking roll into turn!
            Matrix.translateM(modelMat, 0, ox, oy, oz)
            if (rotY != 0f) Matrix.rotateM(modelMat, 0, rotY, 0f, 1f, 0f)
            if (rotX != 0f) Matrix.rotateM(modelMat, 0, rotX, 1f, 0f, 0f)
            Matrix.scaleM(modelMat, 0, sx, sy, sz)
        }

        // Fuselage + Cockpit Canopy
        hPart(0f, 0f, 0f, 2.2f, 1.8f, 6.2f)
        drawPbrPart(armorMat, ShapeKind.BOX, r = 0.28f, g = 0.31f, b = 0.33f)
        hPart(0f, 0.15f, -3.2f, 1.8f, 1.2f, 1.8f)
        drawPbrPart(glassMat, ShapeKind.SPHERE, emR = 0.12f, emG = 0.35f, emB = 0.55f)
        // Tail Boom & Vertical Fin
        hPart(0f, 0.35f, 5.2f, 0.72f, 0.72f, 6.8f)
        drawPbrPart(armorMat, ShapeKind.BOX, r = 0.26f, g = 0.29f, b = 0.31f)
        hPart(0f, 1.2f, 8.2f, 0.25f, 2.4f, 1.3f)
        drawPbrPart(gunMat, ShapeKind.BOX)
        // Fast-spinning Main Rotor Blades
        val spin = sim.timeSec * 1450f
        hPart(0f, 1.32f, -0.3f, 12.2f, 0.08f, 0.42f, rotY = spin)
        drawPbrPart(gunMat, ShapeKind.BOX)
        hPart(0f, 1.32f, -0.3f, 0.42f, 0.08f, 12.2f, rotY = spin)
        drawPbrPart(gunMat, ShapeKind.BOX)
        // Tail Rotor
        hPart(0.32f, 1.6f, 8.2f, 0.08f, 2.2f, 0.24f, rotX = spin * 1.4f)
        drawPbrPart(gunMat, ShapeKind.BOX)
        // Blinking Navigation Strobes + Searchlight
        val strobe = if (sin(sim.timeSec * 10f) > 0.2f) 3.2f else 0.1f
        hPart(-1.45f, -0.3f, 0.1f, 0.28f, 0.28f, 0.28f)
        drawPbrPart(glassMat, ShapeKind.SPHERE, emR = strobe, emG = 0.15f, emB = 0.12f)
        hPart(1.45f, -0.3f, 0.1f, 0.28f, 0.28f, 0.28f)
        drawPbrPart(glassMat, ShapeKind.SPHERE, emR = 0.15f, emG = strobe, emB = 0.2f)
        hPart(0f, -1.05f, -2.5f, 0.52f, 0.42f, 0.52f)
        drawPbrPart(glassMat, ShapeKind.SPHERE, emR = 3.2f, emG = 2.9f, emB = 2.0f)
    }

    private fun renderObjectiveBeacon(vpMat: FloatArray) {
        val bx = sim.world.objectiveBeaconX
        val bz = sim.world.objectiveBeaconZ
        val pulse = 0.65f + 0.35f * sin(sim.timeSec * 4.2f)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(particleProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(particleProg, "uViewProj"), 1, false, vpMat, 0)
        val yawRad = Math3D.degToRad(sim.yawDeg)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(particleProg, "uCamRight"), cos(yawRad), 0f, sin(yawRad))
        GLES30.glUniform3f(GLES30.glGetUniformLocation(particleProg, "uCamUp"), 0f, 1f, 0f)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(particleProg, "uMode"), 3)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(particleProg, "uWorldPos"), bx, 8.5f, bz)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(particleProg, "uSize"), 1.65f + pulse * 0.4f, 17f)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(particleProg, "uColor"), 0.96f, 0.68f, 0.14f, 0.28f * pulse)
        meshes.billboardQuad.draw()
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun renderFirstPersonWeapon(aspect: Float, sunNx: Float, sunNy: Float, sunNz: Float, numLights: Int) {
        Matrix.perspectiveM(weaponProj, 0, 62f, aspect, 0.05f, 15f)
        Matrix.setIdentityM(weaponViewProj, 0)
        Matrix.multiplyMM(weaponViewProj, 0, weaponProj, 0, weaponViewProj, 0)
        bindPbrUniforms(weaponViewProj, 0f, 0f, 0f, sunNx, sunNy, sunNz, numLights, false)

        val wp = sim.activeWeapon
        val gunMat = textures.get(MaterialId.GUNMETAL)
        val polymerMat = textures.get(MaterialId.METAL_ARMOR)
        val opticMat = textures.get(MaterialId.OPTIC_GLASS)
        val skinMat = textures.get(MaterialId.SKIN)
        val camoMat = textures.get(MaterialId.CAMO_ALLY)

        val swayX = sin(sim.timeSec * 1.6f) * 0.008f + sin(sim.bobPhase * 0.5f) * 0.018f * sim.bobAmt
        val swayY = cos(sim.timeSec * 2.1f) * 0.006f + kotlin.math.abs(cos(sim.bobPhase * 0.5f)) * 0.014f * sim.bobAmt
        val reloadDrop = if (sim.reloadTimer > 0f) sin((sim.reloadTimer / wp.reloadTimeSec) * 3.14159f) * 0.22f else 0f
        val swapDrop = sim.swapAnim * 0.26f
        val inspectRoll = if (sim.inspectTimer > 0f) sin((sim.inspectTimer / 2.1f) * 3.14159f) * 44f else 0f
        val meleePush = sin(sim.meleeTimer * 3.14159f) * 0.22f

        val baseX = Math3D.lerp(0.24f, 0.0f, sim.adsBlend) + swayX * Math3D.lerp(1f, 0.22f, sim.adsBlend)
        val baseY = Math3D.lerp(-0.22f, -0.135f, sim.adsBlend) - swayY * Math3D.lerp(1f, 0.25f, sim.adsBlend) - reloadDrop - swapDrop
        val baseZ = -0.44f + sim.weaponKickZ * 0.085f - meleePush

        fun part(ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, rotX: Float = 0f, rotZ: Float = 0f) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, baseX, baseY, baseZ)
            Matrix.rotateM(modelMat, 0, sim.weaponKickZ * 7.5f + reloadDrop * 55f, 1f, 0f, 0f)
            Matrix.rotateM(modelMat, 0, inspectRoll - (if (sim.input.sprintHeld && !sim.input.adsHeld) 18f else 0f), 0f, 0f, 1f)
            Matrix.translateM(modelMat, 0, ox, oy, oz)
            if (rotX != 0f) Matrix.rotateM(modelMat, 0, rotX, 1f, 0f, 0f)
            if (rotZ != 0f) Matrix.rotateM(modelMat, 0, rotZ, 0f, 0f, 1f)
            Matrix.scaleM(modelMat, 0, sx, sy, sz)
        }

        // Upper & Lower Receiver
        part(0f, 0.01f, 0f, 0.068f, 0.088f, 0.36f)
        drawPbrPart(gunMat, ShapeKind.BOX, r = 0.9f, g = 0.92f, b = 0.96f)
        // Handguard / Forend
        part(0f, 0.018f, -0.26f, 0.058f, 0.064f, wp.barrelLength * 0.55f)
        drawPbrPart(polymerMat, ShapeKind.BOX, r = 0.65f, g = 0.64f, b = 0.56f)
        // Barrel & Optional Suppressor
        val suppressed = sim.loadout.attachment == OpticAttachment.SUPPRESSED
        part(0f, 0.022f, -wp.barrelLength * 0.65f, if (suppressed) 0.044f else 0.022f, if (suppressed) 0.044f else 0.022f, wp.barrelLength * 0.55f)
        drawPbrPart(gunMat, ShapeKind.BOX, r = 0.55f, g = 0.56f, b = 0.60f)
        // Curved Magazine
        part(0f, -0.095f, -0.04f, 0.042f, 0.14f, 0.068f, rotX = 12f)
        drawPbrPart(gunMat, ShapeKind.BOX, r = 0.45f, g = 0.42f, b = 0.38f)
        // Rear Tactical Stock
        part(0f, -0.01f, 0.24f, 0.052f, 0.085f, 0.20f)
        drawPbrPart(polymerMat, ShapeKind.BOX, r = 0.50f, g = 0.49f, b = 0.44f)
        // Optic Housing & Emissive Holographic Reticle Glass
        part(0f, 0.072f, 0.02f, 0.054f, 0.048f, 0.095f)
        drawPbrPart(gunMat, ShapeKind.BOX, r = 0.4f, g = 0.4f, b = 0.42f)
        part(0f, 0.078f, 0.02f, 0.036f, 0.032f, 0.01f)
        val dotR = if (sim.loadout.attachment == OpticAttachment.RED_DOT) 2.6f else 0.3f
        val dotG = if (sim.loadout.attachment == OpticAttachment.RED_DOT) 0.3f else 2.2f
        val dotB = if (sim.loadout.attachment == OpticAttachment.RED_DOT) 0.2f else 2.4f
        drawPbrPart(opticMat, ShapeKind.BOX, emR = dotR, emG = dotG, emB = dotB)
        // Picatinny top rail ridge & angled tactical foregrip
        part(0f, 0.056f, -0.14f, 0.028f, 0.012f, 0.34f)
        drawPbrPart(gunMat, ShapeKind.BOX, r = 0.35f, g = 0.35f, b = 0.38f)
        part(0f, -0.042f, -0.24f, 0.032f, 0.085f, 0.045f, rotX = -22f)
        drawPbrPart(polymerMat, ShapeKind.BOX, r = 0.32f, g = 0.32f, b = 0.30f)
        // Extended glowing tactical laser sight beam
        part(0.038f, 0.018f, -wp.barrelLength - 0.95f, 0.005f, 0.005f, 1.9f)
        val lasR = if (sim.loadout.attachment == OpticAttachment.RED_DOT) 2.4f else 0.1f
        val lasG = if (sim.loadout.attachment == OpticAttachment.RED_DOT) 0.15f else 2.2f
        val lasB = if (sim.loadout.attachment == OpticAttachment.RED_DOT) 0.15f else 1.8f
        drawPbrPart(opticMat, ShapeKind.BOX, emR = lasR, emG = lasG, emB = lasB)

        // Operator Forearms (Left & Right hands gripping rifle)
        part(-0.08f, -0.07f, -0.22f, 0.068f, 0.065f, 0.28f, rotZ = 18f)
        drawPbrPart(camoMat, ShapeKind.BOX)
        part(-0.03f, -0.02f, -0.25f, 0.055f, 0.052f, 0.065f)
        drawPbrPart(skinMat, ShapeKind.SPHERE)
        part(0.06f, -0.10f, 0.12f, 0.068f, 0.065f, 0.22f)
        drawPbrPart(camoMat, ShapeKind.BOX)

        // Emissive Muzzle Flash Star Burst
        if (sim.playerMuzzleFlash > 0.12f) {
            part(0f, 0.022f, -wp.barrelLength - 0.08f, 0.24f * sim.playerMuzzleFlash, 0.24f * sim.playerMuzzleFlash, 0.12f, rotZ = sim.timeSec * 120f)
            drawPbrPart(opticMat, ShapeKind.SPHERE, emR = 3.8f, emG = 2.4f, emB = 0.7f)
        }
    }

    private fun renderVolumetricsAndParticles(vpMat: FloatArray, camX: Float, camY: Float, camZ: Float, sunNx: Float, sunNy: Float, sunNz: Float) {
        val yawRad = Math3D.degToRad(sim.yawDeg)
        val pitchRad = Math3D.degToRad(sim.pitchDeg)
        val rx = cos(yawRad); val ry = 0f; val rz = sin(yawRad)
        val ux = -sin(yawRad) * sin(pitchRad); val uy = cos(pitchRad); val uz = cos(yawRad) * sin(pitchRad)

        GLES30.glUseProgram(particleProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(particleProg, "uViewProj"), 1, false, vpMat, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(particleProg, "uCamRight"), rx, ry, rz)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(particleProg, "uCamUp"), ux, uy, uz)
        val uPos = GLES30.glGetUniformLocation(particleProg, "uWorldPos")
        val uSize = GLES30.glGetUniformLocation(particleProg, "uSize")
        val uCol = GLES30.glGetUniformLocation(particleProg, "uColor")
        val uMode = GLES30.glGetUniformLocation(particleProg, "uMode")

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)

        // Volumetric Sun God-Ray Shafts in Dawn/Noon
        if (sim.settings.volumetricsEnabled && !sim.weather.isNight) {
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glUniform1i(uMode, 3)
            val shaftPos = arrayOf(
                floatArrayOf(-8f, 6.5f, -10f),
                floatArrayOf(6f, 7.0f, -6f),
                floatArrayOf(0f, 7.2f, -20f)
            )
            for (sp in shaftPos) {
                GLES30.glUniform3f(uPos, sp[0], sp[1], sp[2])
                GLES30.glUniform2f(uSize, 7.5f, 16f)
                GLES30.glUniform4f(uCol, sim.weather.sunColor[0], sim.weather.sunColor[1], sim.weather.sunColor[2], 0.085f)
                meshes.billboardQuad.draw()
            }
        }

        // Standard Alpha particles (smoke, dust, blood mist, rain, wood debris)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        for (p in sim.particles) {
            if (!p.active || p.kind.additive) continue
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            GLES30.glUniform1i(uMode, p.kind.mode)
            GLES30.glUniform3f(uPos, p.x, p.y, p.z)
            GLES30.glUniform2f(uSize, p.sizeX, p.sizeY)
            GLES30.glUniform4f(uCol, p.r, p.g, p.b, p.a * t)
            meshes.billboardQuad.draw()
        }

        // Additive Emissive particles (fireballs, tracers, sparks, muzzle glow)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        for (p in sim.particles) {
            if (!p.active || !p.kind.additive) continue
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            GLES30.glUniform1i(uMode, p.kind.mode)
            GLES30.glUniform3f(uPos, p.x, p.y, p.z)
            GLES30.glUniform2f(uSize, p.sizeX, p.sizeY)
            GLES30.glUniform4f(uCol, p.r * 1.4f, p.g * 1.4f, p.b * 1.4f, p.a * t)
            meshes.billboardQuad.draw()
        }

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun renderBloomPasses() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        // Bright extract -> A
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA)
        GLES30.glViewport(0, 0, bloomW, bloomH)
        GLES30.glUseProgram(brightProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(brightProg, "uSceneTex"), 0)
        meshes.screenQuad.draw()

        // Horizontal blur A -> B
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboB)
        GLES30.glUseProgram(blurProg)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(blurProg, "uTex"), 0)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(blurProg, "uDir"), 1.6f / bloomW, 0f)
        meshes.screenQuad.draw()

        // Vertical blur B -> A
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexB)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(blurProg, "uDir"), 0f, 1.6f / bloomH)
        meshes.screenQuad.draw()
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawShape(shape: ShapeKind) {
        when (shape) {
            ShapeKind.BOX -> meshes.box.draw()
            ShapeKind.CYLINDER -> meshes.cylinder.draw()
            ShapeKind.SPHERE -> meshes.sphere.draw()
            ShapeKind.PLANE -> meshes.plane.draw()
        }
    }

    fun release() {
        deleteFbos()
        textures.dispose()
        meshes.dispose()
    }
}
