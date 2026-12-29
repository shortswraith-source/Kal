package com.example.ui

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.HudSnapshot
import com.example.core.MatchResult
import com.example.engine.FpsRenderer
import com.example.ui.theme.AmberGold
import com.example.ui.theme.FriendlyEmerald
import com.example.ui.theme.HostileCrimson
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.ShieldBlue
import com.example.ui.theme.TacticalBlack
import com.example.ui.theme.TacticalBorder
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalObsidian
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun GameScreen(
    vm: GameViewModel,
    hud: HudSnapshot,
    paused: Boolean
) {
    BackHandler { vm.togglePause() }

    val glViewRef = remember { arrayOfNulls<GLSurfaceView>(1) }
    val renderer = remember { FpsRenderer(vm.sim) { snap -> vm.onHudSnapshot(snap) } }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> glViewRef[0]?.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> glViewRef[0]?.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            glViewRef[0]?.onPause()
            glViewRef[0]?.queueEvent { renderer.release() }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(TacticalBlack)) {
        // 1. Live Multi-Pass GLES 3.0 Viewport
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    preserveEGLContextOnPause = true
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    glViewRef[0] = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Fullscreen Touch-Look Aim Pad (right half + drags anywhere not claimed by buttons)
        LookDragPad(
            onLookDelta = { dx, dy -> vm.sim.input.addLookDelta(dx, dy) },
            modifier = Modifier.fillMaxSize()
        )

        // 3. Center Crosshair / ADS / Sniper Scope Reticle + Hitmarker + Directional Damage Arc
        CenterReticleOverlay(hud = hud, modifier = Modifier.fillMaxSize())

        // 4. Tactical HUD Safe Area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Top Left: Radar Minimap + Squad/Enemy Count
            Column(modifier = Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RadarMinimap(hud = hud)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniStatPill("ALLY ${hud.aliveAllies}", FriendlyEmerald)
                    MiniStatPill("HOSTILE ${hud.aliveEnemies}", HostileCrimson)
                }
            }

            // Top Center: Compass Strip & Objective Banner
            Column(
                modifier = Modifier.align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompassBar(headingDeg = hud.headingDeg)
                Box(
                    modifier = Modifier
                        .background(TacticalObsidian.copy(alpha = 0.78f), CutCornerShape(4.dp))
                        .border(1.dp, AmberGold.copy(alpha = 0.65f), CutCornerShape(4.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(hud.objectiveText, style = MaterialTheme.typography.labelMedium, color = AmberGold)
                }
                if (hud.objectiveProgress > 0.01f && hud.objectiveProgress < 1f) {
                    LinearProgressIndicator(
                        progress = { hud.objectiveProgress },
                        color = AmberGold,
                        trackColor = TacticalSlate,
                        modifier = Modifier.width(160.dp).height(4.dp)
                    )
                }
                if (hud.grenadeWarning) {
                    Text(
                        "⚠ FRAG GRENADE NEAR",
                        style = MaterialTheme.typography.labelLarge,
                        color = HostileCrimson
                    )
                }
            }

            // Top Right: FPS Lock Telemetry, Pause & Kill Feed
            Column(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniStatPill("${hud.fps} FPS • ${hud.renderScalePct}%", FriendlyEmerald)
                    if (hud.indoorEcho) MiniStatPill("ECHO", TacticalCyan)
                    IconButton(
                        onClick = { vm.togglePause() },
                        modifier = Modifier
                            .background(TacticalObsidian.copy(alpha = 0.75f), CutCornerShape(6.dp))
                            .border(1.dp, TacticalBorder, CutCornerShape(6.dp))
                            .testTag("hud_pause_button")
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = "Pause", tint = AmberGold)
                    }
                }
                hud.killFeed.forEach { k ->
                    Box(
                        modifier = Modifier
                            .background(TacticalObsidian.copy(alpha = 0.72f), CutCornerShape(3.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${k.killer} [${k.weapon}]${if (k.isHeadshot) " ★" else ""} ${k.victim}",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
                            color = if (k.isFriendlyKill) AmberGold else HostileCrimson
                        )
                    }
                }
            }

            // Center-bottom Tactical Radio Callout (Male / Female Operators)
            if (hud.radioCallout.isNotEmpty()) {
                Surface(
                    shape = CutCornerShape(6.dp),
                    color = TacticalObsidian.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, if (hud.isFemaleSpeaker) TacticalCyan else AmberGold),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 74.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(hud.radioSpeaker, style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp), color = if (hud.isFemaleSpeaker) TacticalCyan else AmberGold)
                        Text(hud.radioCallout, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                }
            }

            // Contextual Objective Interact Prompt
            if (hud.canInteract) {
                Surface(
                    shape = CutCornerShape(6.dp),
                    color = AmberGold.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 86.dp)
                        .height(48.dp)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown()
                                vm.sim.input.interactHeld = true
                                do {
                                    val ev = awaitPointerEvent()
                                } while (ev.changes.any { it.pressed })
                                vm.sim.input.interactHeld = false
                            }
                        }
                        .testTag("hud_interact_button")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                        Text(hud.interactPrompt, style = MaterialTheme.typography.titleMedium, color = TacticalBlack)
                    }
                }
            }

            // Bottom Left: Virtual Joystick + Health/Armor Bars + Lean Buttons
            Row(
                modifier = Modifier.align(Alignment.BottomStart),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HoldActionButton("L", active = hud.leanAmount < -0.2f, size = 48, tag = "lean_left_btn") { down ->
                            vm.sim.input.leanTarget = if (down) -1f else 0f
                        }
                        HoldActionButton("R", active = hud.leanAmount > 0.2f, size = 48, tag = "lean_right_btn") { down ->
                            vm.sim.input.leanTarget = if (down) 1f else 0f
                        }
                    }
                    VirtualJoystick(
                        onMove = { mx, my ->
                            vm.sim.input.moveX = mx
                            vm.sim.input.moveY = my
                            vm.sim.input.sprintHeld = my > 0.82f
                        }
                    )
                }

                // Compact Health / Armor / K-D readout
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.width(128.dp).padding(bottom = 8.dp)) {
                    Text("HP ${hud.health.toInt()}", fontFamily = JetBrainsMono, fontSize = 11.sp, color = if (hud.health < 35f) HostileCrimson else TextPrimary)
                    LinearProgressIndicator(
                        progress = { (hud.health / hud.maxHealth).coerceIn(0f, 1f) },
                        color = if (hud.health < 35f) HostileCrimson else FriendlyEmerald,
                        trackColor = TacticalObsidian,
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(CutCornerShape(2.dp))
                    )
                    LinearProgressIndicator(
                        progress = { (hud.armor / hud.maxArmor).coerceIn(0f, 1f) },
                        color = ShieldBlue,
                        trackColor = TacticalObsidian,
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CutCornerShape(2.dp))
                    )
                    Text("K:${hud.kills}  HS:${hud.headshots}  D:${hud.deaths}", style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp), color = TextSecondary)
                }
            }

            // Bottom Right: Ergonomic Action Cluster + Weapon/Ammo Card
            Column(
                modifier = Modifier.align(Alignment.BottomEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TapActionButton("BASH", tag = "melee_btn") {
                            vm.sim.input.triggerMelee()
                            vm.hapticPulse(20L)
                        }
                        TapActionButton("INSP", tag = "inspect_btn") { vm.sim.input.triggerInspect() }
                        TapActionButton("FRAG ${hud.grenades}", tag = "grenade_btn") { vm.sim.input.triggerGrenade() }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TapActionButton("JUMP", tag = "jump_btn") { vm.sim.input.triggerJump() }
                        TapActionButton(if (hud.isCrouching) "STAND" else "CROUCH", active = hud.isCrouching, tag = "crouch_btn") {
                            vm.sim.input.crouchToggle = !vm.sim.input.crouchToggle
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HoldActionButton("ADS", active = hud.isAds, size = 56, accent = TacticalCyan, tag = "ads_btn") { down ->
                            vm.sim.input.adsHeld = down
                        }
                        TapActionButton("RELOAD", tag = "reload_btn") { vm.sim.input.triggerReload() }
                    }
                    // Big Ergonomic Fire Button
                    Surface(
                        shape = CircleShape,
                        color = AmberGold.copy(alpha = 0.88f),
                        border = BorderStroke(2.dp, Color.White.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .size(76.dp)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown()
                                    vm.sim.input.fireHeld = true
                                    vm.hapticPulse(12L)
                                    do {
                                        val ev = awaitPointerEvent()
                                    } while (ev.changes.any { it.pressed })
                                    vm.sim.input.fireHeld = false
                                }
                            }
                            .testTag("fire_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("FIRE", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = TacticalBlack)
                        }
                    }
                }

                // Weapon & Ammo Card + Swap Button
                Surface(
                    shape = CutCornerShape(6.dp),
                    color = TacticalObsidian.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, TacticalBorder),
                    modifier = Modifier
                        .clickable { vm.sim.input.triggerSwap() }
                        .testTag("weapon_swap_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = "Swap Weapon", tint = AmberGold, modifier = Modifier.size(18.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (hud.isReloading) "RELOADING ${(hud.reloadProgress * 100).toInt()}%" else hud.weaponName,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
                                color = AmberGold
                            )
                            Text(
                                text = "${hud.ammoInMag} / ${hud.reserveAmmo}",
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = if (hud.ammoInMag <= 5) HostileCrimson else TextPrimary
                            )
                        }
                    }
                }
            }

            // Killstreak / Headshot Banner Pop
            if (hud.streakAlpha > 0.05f && hud.streakBanner.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 110.dp)
                        .background(TacticalObsidian.copy(alpha = 0.80f * hud.streakAlpha), CutCornerShape(6.dp))
                        .border(1.5.dp, AmberGold.copy(alpha = hud.streakAlpha), CutCornerShape(6.dp))
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = hud.streakBanner,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = AmberGold.copy(alpha = hud.streakAlpha)
                    )
                }
            }
        }

        // 5. Pause Menu Overlay
        if (paused && hud.matchResult == MatchResult.ACTIVE) {
            Box(
                modifier = Modifier.fillMaxSize().background(TacticalBlack.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CutCornerShape(10.dp),
                    color = TacticalObsidian,
                    border = BorderStroke(1.dp, AmberGold),
                    modifier = Modifier.width(300.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("PAUSED", style = MaterialTheme.typography.headlineLarge, color = AmberGold)
                        Button(
                            onClick = { vm.togglePause() },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = TacticalBlack),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_resume_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("RESUME", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = { vm.deployMatch() },
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalSlate, contentColor = TextPrimary),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_restart_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("REDEPLOY", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = { vm.exitToMenu() },
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalSlate, contentColor = HostileCrimson),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_menu_btn")
                        ) {
                            Text("EXFIL MENU", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }

        // 6. Victory / Defeat Debrief Overlay
        if (hud.matchResult != MatchResult.ACTIVE) {
            val won = hud.matchResult == MatchResult.VICTORY
            Box(
                modifier = Modifier.fillMaxSize().background(TacticalBlack.copy(alpha = 0.84f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CutCornerShape(10.dp),
                    color = TacticalObsidian,
                    border = BorderStroke(2.dp, if (won) FriendlyEmerald else HostileCrimson),
                    modifier = Modifier.width(340.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (won) "MISSION COMPLETE" else "KIA — SQUAD DOWN",
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (won) FriendlyEmerald else HostileCrimson
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            DebriefStat("KILLS", "${hud.kills}")
                            DebriefStat("HS", "${hud.headshots}")
                            DebriefStat("ACC", "${hud.accuracyPct}%")
                            DebriefStat("STREAK", "${hud.bestStreak}")
                            DebriefStat("TIME", "${hud.elapsedSec}s")
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = { vm.deployMatch() },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = TacticalBlack),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("debrief_redeploy_btn")
                        ) {
                            Text("REDEPLOY", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = { vm.exitToMenu() },
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalSlate, contentColor = TextPrimary),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("debrief_menu_btn")
                        ) {
                            Text("EXFIL MENU", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LookDragPad(onLookDelta: (Float, Float) -> Unit, modifier: Modifier) {
    Box(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.position.x < size.width * 0.28f) return@awaitEachGesture
                var last = down.position
                val pointerId = down.id
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) break
                    val dx = (change.position.x - last.x) * 0.22f
                    val dy = (last.y - change.position.y) * 0.20f
                    if (dx != 0f || dy != 0f) onLookDelta(dx, dy)
                    last = change.position
                    change.consume()
                }
            }
        }
    )
}

@Composable
private fun VirtualJoystick(onMove: (Float, Float) -> Unit) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .size(116.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val maxR = size.width * 0.36f
                    fun update(px: Float, py: Float) {
                        var dx = px - cx
                        var dy = py - cy
                        val d = sqrt(dx * dx + dy * dy)
                        if (d > maxR) {
                            dx = dx / d * maxR
                            dy = dy / d * maxR
                        }
                        knobX = dx
                        knobY = dy
                        onMove(dx / maxR, -dy / maxR)
                    }
                    update(down.position.x, down.position.y)
                    val pid = down.id
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == pid } ?: break
                        if (!ch.pressed) break
                        update(ch.position.x, ch.position.y)
                        ch.consume()
                    }
                    knobX = 0f
                    knobY = 0f
                    onMove(0f, 0f)
                }
            }
            .testTag("virtual_joystick")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(TacticalObsidian.copy(alpha = 0.52f), radius = size.width * 0.44f, center = c)
            drawCircle(TacticalBorder, radius = size.width * 0.44f, center = c, style = Stroke(2f))
            drawCircle(AmberGold.copy(alpha = 0.85f), radius = size.width * 0.17f, center = Offset(c.x + knobX, c.y + knobY))
        }
    }
}

@Composable
private fun CenterReticleOverlay(hud: HudSnapshot, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f

        if (hud.isSniperScoped) {
            // Precision mil-dot sniper scope crosshair
            drawLine(Color.Black, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 2.5f)
            drawLine(Color.Black, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2.5f)
            drawCircle(AmberGold, radius = 3.5f, center = Offset(cx, cy))
            for (i in 1..4) {
                val off = i * 26f
                drawLine(Color.Black, Offset(cx - 8f, cy + off), Offset(cx + 8f, cy + off), strokeWidth = 2f)
                drawLine(Color.Black, Offset(cx + off, cy - 8f), Offset(cx + off, cy + 8f), strokeWidth = 2f)
                drawLine(Color.Black, Offset(cx - off, cy - 8f), Offset(cx - off, cy + 8f), strokeWidth = 2f)
            }
        } else {
            // Dynamic hipfire crosshair that tightens during ADS and glows crimson when locked on enemy
            val gap = (10f + hud.spreadFactor * 14f) * (if (hud.isAds) 0.45f else 1f)
            val len = 10f
            val col = when {
                hud.targetLocked -> HostileCrimson
                hud.isAds -> TacticalCyan
                else -> Color.White.copy(alpha = 0.88f)
            }
            drawLine(col, Offset(cx - gap - len, cy), Offset(cx - gap, cy), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawLine(col, Offset(cx + gap, cy), Offset(cx + gap + len, cy), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawLine(col, Offset(cx, cy - gap - len), Offset(cx, cy - gap), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawLine(col, Offset(cx, cy + gap), Offset(cx, cy + gap + len), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawCircle(if (hud.targetLocked) HostileCrimson else if (hud.isAds) AmberGold else Color.White, radius = 2.4f, center = Offset(cx, cy))
        }

        // Hitmarker / Headshot / Kill X Marker
        if (hud.hitMarkerAlpha > 0.04f) {
            val hCol = when {
                hud.hitMarkerKill -> HostileCrimson
                hud.hitMarkerHeadshot -> AmberGold
                else -> Color.White
            }.copy(alpha = hud.hitMarkerAlpha)
            val s0 = 7f; val s1 = 18f
            val sw = if (hud.hitMarkerKill || hud.hitMarkerHeadshot) 3.4f else 2.2f
            drawLine(hCol, Offset(cx - s1, cy - s1), Offset(cx - s0, cy - s0), strokeWidth = sw)
            drawLine(hCol, Offset(cx + s0, cy - s0), Offset(cx + s1, cy - s1), strokeWidth = sw)
            drawLine(hCol, Offset(cx - s1, cy + s1), Offset(cx - s0, cy + s0), strokeWidth = sw)
            drawLine(hCol, Offset(cx + s0, cy + s0), Offset(cx + s1, cy + s1), strokeWidth = sw)
        }

        // Directional Damage Indicator Arc
        if (hud.damageFlashAlpha > 0.05f) {
            val r = min(size.width, size.height) * 0.24f
            val ang = hud.damageAngleRad - (PI / 2.0).toFloat()
            val px = cx + cos(ang) * r
            val py = cy + sin(ang) * r
            drawCircle(HostileCrimson.copy(alpha = hud.damageFlashAlpha * 0.85f), radius = 14f, center = Offset(px, py))
        }
    }
}

@Composable
private fun RadarMinimap(hud: HudSnapshot) {
    Surface(
        shape = CircleShape,
        color = TacticalObsidian.copy(alpha = 0.78f),
        border = BorderStroke(1.5.dp, AmberGold.copy(alpha = 0.65f)),
        modifier = Modifier.size(92.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val r = size.width * 0.44f
            drawCircle(TacticalBorder.copy(alpha = 0.45f), radius = r * 0.55f, center = c, style = Stroke(1f))
            drawLine(TacticalBorder.copy(alpha = 0.4f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1f)
            drawLine(TacticalBorder.copy(alpha = 0.4f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1f)
            // Player center chevron
            drawCircle(Color.White, radius = 3.5f, center = c)
            hud.blips.forEach { b ->
                val bx = c.x + b.dx * r
                val by = c.y - b.dy * r
                val col = when {
                    b.isObjective -> AmberGold
                    b.isEnemy -> HostileCrimson
                    else -> FriendlyEmerald
                }
                drawCircle(col, radius = if (b.isObjective) 4.8f else 3.6f, center = Offset(bx, by))
            }
        }
    }
}

@Composable
private fun CompassBar(headingDeg: Float) {
    val label = when {
        headingDeg < 22.5f || headingDeg >= 337.5f -> "N"
        headingDeg < 67.5f -> "NE"
        headingDeg < 112.5f -> "E"
        headingDeg < 157.5f -> "SE"
        headingDeg < 202.5f -> "S"
        headingDeg < 247.5f -> "SW"
        headingDeg < 292.5f -> "W"
        else -> "NW"
    }
    Box(
        modifier = Modifier
            .background(TacticalObsidian.copy(alpha = 0.68f), CutCornerShape(4.dp))
            .padding(horizontal = 14.dp, vertical = 2.dp)
    ) {
        Text(
            text = "$label  ${headingDeg.toInt().toString().padStart(3, '0')}°",
            fontFamily = JetBrainsMono,
            fontSize = 11.sp,
            color = TextPrimary
        )
    }
}

@Composable
private fun MiniStatPill(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .background(TacticalObsidian.copy(alpha = 0.78f), CutCornerShape(4.dp))
            .border(1.dp, accent.copy(alpha = 0.55f), CutCornerShape(4.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp), color = accent)
    }
}

@Composable
private fun TapActionButton(label: String, active: Boolean = false, tag: String, onClick: () -> Unit) {
    Surface(
        shape = CutCornerShape(6.dp),
        color = if (active) AmberGold.copy(alpha = 0.85f) else TacticalObsidian.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, if (active) AmberGold else TacticalBorder),
        modifier = Modifier
            .height(48.dp)
            .width(64.dp)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) TacticalBlack else TextPrimary)
        }
    }
}

@Composable
private fun HoldActionButton(
    label: String,
    active: Boolean = false,
    size: Int = 52,
    accent: Color = AmberGold,
    tag: String,
    onHold: (Boolean) -> Unit
) {
    Surface(
        shape = CutCornerShape(6.dp),
        color = if (active) accent.copy(alpha = 0.85f) else TacticalObsidian.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, if (active) accent else TacticalBorder),
        modifier = Modifier
            .size(size.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    onHold(true)
                    do {
                        val ev = awaitPointerEvent()
                    } while (ev.changes.any { it.pressed })
                    onHold(false)
                }
            }
            .testTag(tag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (active) TacticalBlack else accent)
        }
    }
}

@Composable
private fun DebriefStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = AmberGold)
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp), color = TextSecondary)
    }
}
