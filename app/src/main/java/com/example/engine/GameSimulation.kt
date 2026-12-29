package com.example.engine

import com.example.audio.SpatialAudioEngine
import com.example.core.Difficulty
import com.example.core.GameMode
import com.example.core.GameSettings
import com.example.core.HudSnapshot
import com.example.core.KillFeedEntry
import com.example.core.MatchResult
import com.example.core.Math3D
import com.example.core.PlayerLoadout
import com.example.core.RadarBlip
import com.example.core.SoldierGender
import com.example.core.Vec3
import com.example.core.WeaponId
import com.example.core.WeatherPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class SoldierEntity(
    val id: Int,
    val callsign: String,
    val isEnemy: Boolean,
    val gender: SoldierGender,
    val weapon: WeaponId,
    var x: Float,
    var y: Float,
    var z: Float,
    var yawDeg: Float,
    var hp: Float,
    var maxHp: Float
) {
    var alive = true
    var vx = 0f
    var vy = 0f
    var vz = 0f
    var walkPhase = Random.nextFloat() * 6.28f
    var aimPitchDeg = 0f
    var leanAmount = 0f
    var crouchBlend = 0f
    var hitFlinch = 0f
    var muzzleFlash = 0f
    var fireCooldown = 0.6f + Random.nextFloat() * 0.8f
    var stateTimer = 0f
    var coverTargetX = x
    var coverTargetZ = z
    var strafeDir = if (Random.nextBoolean()) 1f else -1f
    var alertLevel = 0f

    // Ragdoll tumble state on death
    var ragdollPitch = 0f
    var ragdollRoll = 0f
    var ragdollAngVelP = 0f
    var ragdollAngVelR = 0f
    var deathTimer = 0f
    var respawnTimer = 0f
}

enum class ParticleKind(val mode: Int, val additive: Boolean) {
    SMOKE(0, false),
    FIRE(0, true),
    SPARK(1, true),
    MUZZLE(0, true),
    BLOOD(2, false),
    DUST(0, false),
    RAIN(1, false),
    DEBRIS(1, false),
    TRACER(1, true)
}

class Particle(
    var active: Boolean = false,
    var kind: ParticleKind = ParticleKind.DUST,
    var x: Float = 0f, var y: Float = 0f, var z: Float = 0f,
    var vx: Float = 0f, var vy: Float = 0f, var vz: Float = 0f,
    var sizeX: Float = 0.2f, var sizeY: Float = 0.2f,
    var r: Float = 1f, var g: Float = 1f, var b: Float = 1f, var a: Float = 1f,
    var life: Float = 0f, var maxLife: Float = 1f,
    var gravity: Float = 0f
)

class Decal(
    val x: Float, val y: Float, val z: Float,
    val nx: Float, val ny: Float, val nz: Float,
    val size: Float,
    val type: Int // 0=blood, 1=bullet, 2=scorch
)

class GrenadeEntity(
    var x: Float, var y: Float, var z: Float,
    var vx: Float, var vy: Float, var vz: Float,
    var fuse: Float = 2.0f,
    var active: Boolean = true
)

class DynamicFlash(
    var x: Float, var y: Float, var z: Float,
    var range: Float,
    var r: Float, var g: Float, var b: Float,
    var intensity: Float,
    var life: Float,
    val maxLife: Float
)

class InputState {
    @Volatile var moveX = 0f // -1 left .. +1 right
    @Volatile var moveY = 0f // -1 back .. +1 forward
    @Volatile var fireHeld = false
    @Volatile var adsHeld = false
    @Volatile var sprintHeld = false
    @Volatile var crouchToggle = false
    @Volatile var leanTarget = 0f // -1, 0, +1
    @Volatile var interactHeld = false

    private val lock = Any()
    private var pendingLookYaw = 0f
    private var pendingLookPitch = 0f
    private var pendingJump = false
    private var pendingReload = false
    private var pendingSwap = false
    private var pendingGrenade = false
    private var pendingInspect = false
    private var pendingMelee = false

    fun addLookDelta(dxDeg: Float, dyDeg: Float) {
        synchronized(lock) {
            pendingLookYaw += dxDeg
            pendingLookPitch += dyDeg
        }
    }

    fun consumeLook(): Pair<Float, Float> {
        synchronized(lock) {
            val res = Pair(pendingLookYaw, pendingLookPitch)
            pendingLookYaw = 0f
            pendingLookPitch = 0f
            return res
        }
    }

    fun triggerJump() { synchronized(lock) { pendingJump = true } }
    fun triggerReload() { synchronized(lock) { pendingReload = true } }
    fun triggerSwap() { synchronized(lock) { pendingSwap = true } }
    fun triggerGrenade() { synchronized(lock) { pendingGrenade = true } }
    fun triggerInspect() { synchronized(lock) { pendingInspect = true } }
    fun triggerMelee() { synchronized(lock) { pendingMelee = true } }

    fun consumeJump(): Boolean = synchronized(lock) { val v = pendingJump; pendingJump = false; v }
    fun consumeReload(): Boolean = synchronized(lock) { val v = pendingReload; pendingReload = false; v }
    fun consumeSwap(): Boolean = synchronized(lock) { val v = pendingSwap; pendingSwap = false; v }
    fun consumeGrenade(): Boolean = synchronized(lock) { val v = pendingGrenade; pendingGrenade = false; v }
    fun consumeInspect(): Boolean = synchronized(lock) { val v = pendingInspect; pendingInspect = false; v }
    fun consumeMelee(): Boolean = synchronized(lock) { val v = pendingMelee; pendingMelee = false; v }
}

class GameSimulation(
    val world: GameWorld,
    val audio: SpatialAudioEngine
) {
    val input = InputState()
    val soldiers = ArrayList<SoldierEntity>(18)
    val particles = Array(520) { Particle() }
    val decals = ArrayList<Decal>(64)
    val grenades = ArrayList<GrenadeEntity>(6)
    val flashes = ArrayList<DynamicFlash>(6)
    val killFeed = ArrayList<KillFeedEntry>(6)

    // Match config
    var mode = GameMode.CAMPAIGN
    var weather = WeatherPreset.DAWN
    var difficulty = Difficulty.REGULAR
    var settings = GameSettings()
    var loadout = PlayerLoadout()
    var paused = false
    var matchResult = MatchResult.ACTIVE
    var timeSec = 0f
    var elapsedMatchSec = 0f

    // Player kinematics & camera feel
    var px = 0f
    var py = 0f
    var pz = 18.5f
    var pvx = 0f
    var pvy = 0f
    var pvz = 0f
    var yawDeg = 0f // 0 looks toward -Z
    var pitchDeg = 0f
    var onGround = true
    var eyeHeight = 1.66f
    var crouchBlend = 0f
    var leanBlend = 0f
    var bobPhase = 0f
    var bobAmt = 0f
    var stepTimer = 0f
    var currentFov = 72f
    var fovKick = 0f
    var shakeAmt = 0f
    var motionBlurAmt = 0f
    var hitAberration = 0f
    var turnSpeedDeg = 0f

    // Player combat state
    var health = 100f
    val maxHealth = 100f
    var armor = 50f
    val maxArmor = 50f
    var regenDelay = 0f
    var activeSlot = 0
    var activeWeapon = WeaponId.M4A1
    val magAmmo = IntArray(2) { 30 }
    val reserveAmmo = IntArray(2) { 180 }
    var grenadesLeft = 3
    var fireCooldown = 0f
    var reloadTimer = 0f
    var inspectTimer = 0f
    var swapAnim = 0f
    var meleeTimer = 0f
    var adsBlend = 0f
    var recoilPitch = 0f
    var recoilYaw = 0f
    var weaponKickZ = 0f
    var playerMuzzleFlash = 0f

    // Hit / Damage feedback
    var hitMarkerAlpha = 0f
    var hitMarkerKill = false
    var hitMarkerHeadshot = false
    var damageFlashAlpha = 0f
    var damageAngleRad = 0f

    // Objectives & scoring
    var kills = 0
    var deaths = 0
    var headshots = 0
    var scoreAlly = 0
    var scoreEnemy = 0
    var targetScore = 25
    var wave = 1
    var objectiveIndex = 0
    var objectiveProgress = 0f
    var objectiveText = "SECURE COMMS RELAY A"
    var canInteract = false
    var radioCallout = ""
    var radioSpeaker = ""
    var radioFemale = false
    var radioTimer = 0f

    // Killstreak & accuracy telemetry
    var shotsFired = 0
    var shotsHit = 0
    var currentStreak = 0
    var bestStreak = 0
    var multiKillCount = 0
    var multiKillTimer = 0f
    var streakBanner = ""
    var streakAlpha = 0f
    var targetLocked = false

    private var particleCursor = 0
    private var nextKillId = 1L
    private var nextSoldierId = 1
    private var ambientTimer = 0f

    private val femaleCallsigns = listOf("NYX", "SIREN", "VALKYRIE", "ATHENA", "NOVA", "KESTREL")
    private val maleCallsigns = listOf("REAPER", "WARDEN", "GHOST", "NOMAD", "SPECTRE", "VIPER")

    fun startMatch(
        newMode: GameMode,
        newWeather: WeatherPreset,
        newDiff: Difficulty,
        newLoadout: PlayerLoadout,
        newSettings: GameSettings
    ) {
        mode = newMode
        weather = newWeather
        difficulty = newDiff
        loadout = newLoadout
        settings = newSettings
        world.resetDestructibles()
        soldiers.clear()
        decals.clear()
        grenades.clear()
        flashes.clear()
        killFeed.clear()
        for (p in particles) p.active = false

        paused = false
        matchResult = MatchResult.ACTIVE
        elapsedMatchSec = 0f
        px = 0f; py = 0f; pz = 19.5f
        pvx = 0f; pvy = 0f; pvz = 0f
        yawDeg = 0f; pitchDeg = 0f
        onGround = true
        health = maxHealth
        armor = maxArmor
        kills = 0; deaths = 0; headshots = 0
        scoreAlly = 0; scoreEnemy = 0
        wave = 1
        objectiveIndex = 0
        objectiveProgress = 0f
        grenadesLeft = 3
        activeSlot = 0
        activeWeapon = loadout.primaryWeapon
        magAmmo[0] = loadout.primaryWeapon.magSize
        reserveAmmo[0] = loadout.primaryWeapon.reserveMax
        magAmmo[1] = loadout.secondaryWeapon.magSize
        reserveAmmo[1] = loadout.secondaryWeapon.reserveMax
        reloadTimer = 0f; fireCooldown = 0f; inspectTimer = 0f; swapAnim = 0f
        recoilPitch = 0f; recoilYaw = 0f; weaponKickZ = 0f
        hitMarkerAlpha = 0f; damageFlashAlpha = 0f
        shakeAmt = 0f; fovKick = 0f; hitAberration = 0f
        currentFov = settings.baseFov
        shotsFired = 0; shotsHit = 0
        currentStreak = 0; bestStreak = 0
        multiKillCount = 0; multiKillTimer = 0f
        streakBanner = ""; streakAlpha = 0f
        targetLocked = false

        spawnSquads()
        updateObjectiveText()
        triggerRadioCallout(
            speaker = "SGT. MAYA VANCE",
            text = when (mode) {
                GameMode.CAMPAIGN -> "Weapons hot. Push to Comms Relay A and secure the sector."
                GameMode.TDM -> "4v4 live fire. Hold courtyard angles and watch flank lanes."
                GameMode.SND -> "Single life. Clear the bunker and plant charge on Relay A."
                GameMode.SURVIVAL -> "Hostile wave incoming! Use cover and explosive barrels."
            },
            isFemale = true
        )
    }

    private fun spawnSquads() {
        // 3 Intelligent AI Teammates (includes FEMALE & MALE soldiers!)
        val allyDefs = listOf(
            Triple("MAYA VANCE", SoldierGender.FEMALE, WeaponId.M4A1),
            Triple("ELENA BROOKS", SoldierGender.FEMALE, WeaponId.MP7A2),
            Triple("MARCUS KANE", SoldierGender.MALE, WeaponId.M4A1)
        )
        allyDefs.forEachIndexed { i, (name, gender, wp) ->
            val sp = world.allySpawns[i % world.allySpawns.size]
            soldiers.add(
                SoldierEntity(
                    id = nextSoldierId++, callsign = name, isEnemy = false,
                    gender = gender, weapon = wp,
                    x = sp.x, y = 0f, z = sp.z, yawDeg = 0f,
                    hp = 120f, maxHp = 120f
                )
            )
        }

        val enemyCount = when (mode) {
            GameMode.CAMPAIGN -> 6
            GameMode.TDM -> 4
            GameMode.SND -> 5
            GameMode.SURVIVAL -> 4 + wave
        }
        spawnEnemyWave(enemyCount)
    }

    private fun spawnEnemyWave(count: Int) {
        val hpBase = 100f * difficulty.enemyHpMult
        for (i in 0 until count) {
            val sp = world.enemySpawns[i % world.enemySpawns.size]
            // Equal mix of realistic female & male enemy soldiers
            val gender = if (i % 2 == 0) SoldierGender.FEMALE else SoldierGender.MALE
            val call = if (gender == SoldierGender.FEMALE) {
                femaleCallsigns[i % femaleCallsigns.size]
            } else {
                maleCallsigns[i % maleCallsigns.size]
            }
            val wp = when {
                i % 4 == 3 -> WeaponId.M2010
                i % 2 == 0 -> WeaponId.M4A1
                else -> WeaponId.MP7A2
            }
            val jx = (Random.nextFloat() - 0.5f) * 3.0f
            val jz = (Random.nextFloat() - 0.5f) * 3.0f
            soldiers.add(
                SoldierEntity(
                    id = nextSoldierId++, callsign = call, isEnemy = true,
                    gender = gender, weapon = wp,
                    x = sp.x + jx, y = 0f, z = sp.z + jz, yawDeg = 180f,
                    hp = hpBase, maxHp = hpBase
                )
            )
        }
    }

    private fun updateObjectiveText() {
        val zone = world.objectiveZones[objectiveIndex.coerceIn(0, world.objectiveZones.lastIndex)]
        world.objectiveBeaconX = zone.x
        world.objectiveBeaconZ = zone.z
        objectiveText = when (mode) {
            GameMode.CAMPAIGN -> when (objectiveIndex) {
                0 -> "SECURE RELAY ALPHA"
                1 -> "BREACH RELAY BRAVO"
                else -> "ELIMINATE HOSTILE SQUAD"
            }
            GameMode.TDM -> "TEAM DEATHMATCH  ${scoreAlly} / $targetScore"
            GameMode.SND -> if (objectiveProgress >= 1f) "DEFEND CHARGE" else "PLANT CHARGE AT BUNKER"
            GameMode.SURVIVAL -> "WAVE $wave — HOLD OUTPOST"
        }
    }

    fun step(rawDt: Float) {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        timeSec += dt
        if (paused || matchResult != MatchResult.ACTIVE) {
            // Keep gentle ambient particles & camera orbit alive
            updateParticles(dt)
            updateAmbientEffects(dt)
            return
        }
        elapsedMatchSec += dt

        // Update APC turret gentle patrol sweep
        world.apcTurretYaw = 24f + sin(timeSec * 0.4f) * 18f

        updatePlayer(dt)
        updateWeapon(dt)
        updateGrenades(dt)
        updateSoldiers(dt)
        updateObjectives(dt)
        updateFlashes(dt)
        updateParticles(dt)
        updateAmbientEffects(dt)
        updateKillFeed(dt)
    }

    private fun updatePlayer(dt: Float) {
        val (dYaw, dPitch) = input.consumeLook()
        val adsSens = if (input.adsHeld) (if (activeWeapon.isSniper) 0.34f else 0.58f) else 1f
        val yawDelta = dYaw * settings.sensitivity * adsSens
        val pitchDelta = dPitch * settings.sensitivity * adsSens
        yawDeg += yawDelta
        pitchDeg = Math3D.clamp(pitchDeg + pitchDelta, -78f, 78f)
        turnSpeedDeg = Math3D.smoothApproach(turnSpeedDeg, sqrt(yawDelta * yawDelta + pitchDelta * pitchDelta) / max(dt, 0.008f), 12f, dt)

        // Recoil recovery
        recoilPitch = Math3D.smoothApproach(recoilPitch, 0f, 11f, dt)
        recoilYaw = Math3D.smoothApproach(recoilYaw, 0f, 11f, dt)
        shakeAmt = max(0f, shakeAmt - dt * 2.8f)
        fovKick = Math3D.smoothApproach(fovKick, 0f, 14f, dt)
        hitAberration = max(0f, hitAberration - dt * 3.5f)
        hitMarkerAlpha = max(0f, hitMarkerAlpha - dt * 3.8f)
        damageFlashAlpha = max(0f, damageFlashAlpha - dt * 1.4f)
        if (radioTimer > 0f) {
            radioTimer -= dt
            if (radioTimer <= 0f) {
                radioCallout = ""
            }
        }

        // Smooth stance & lean
        val targetCrouch = if (input.crouchToggle) 1f else 0f
        crouchBlend = Math3D.smoothApproach(crouchBlend, targetCrouch, 10f, dt)
        eyeHeight = Math3D.lerp(1.66f, 1.06f, crouchBlend)
        leanBlend = Math3D.smoothApproach(leanBlend, input.leanTarget, 11f, dt)

        // Movement vector relative to yaw
        val inX = input.moveX
        val inY = input.moveY
        val moving = abs(inX) > 0.08f || abs(inY) > 0.08f
        val sprinting = input.sprintHeld && inY > 0.35f && !input.adsHeld && !input.crouchToggle && reloadTimer <= 0f
        val moveSpeed = when {
            sprinting -> 7.4f
            input.adsHeld -> 3.4f
            input.crouchToggle -> 3.1f
            else -> 5.2f
        } * activeWeapon.moveSpeedMult

        val yawRad = Math3D.degToRad(yawDeg)
        val fwdX = sin(yawRad)
        val fwdZ = -cos(yawRad)
        val rightX = cos(yawRad)
        val rightZ = sin(yawRad)

        val wishX = fwdX * inY + rightX * inX
        val wishZ = fwdZ * inY + rightZ * inX
        val wishLen = sqrt(wishX * wishX + wishZ * wishZ)
        val normX = if (wishLen > 1f) wishX / wishLen else wishX
        val normZ = if (wishLen > 1f) wishZ / wishLen else wishZ

        val accel = if (onGround) 14f else 5f
        pvx = Math3D.smoothApproach(pvx, normX * moveSpeed, accel, dt)
        pvz = Math3D.smoothApproach(pvz, normZ * moveSpeed, accel, dt)

        if (input.consumeJump() && onGround) {
            pvy = 6.2f
            onGround = false
            input.crouchToggle = false
        }
        pvy -= 16.8f * dt

        // Move with clean AABB wall-sliding
        val radius = 0.42f
        val nextX = Math3D.clamp(px + pvx * dt, -32.2f, 32.2f)
        if (!collidesWorld(nextX, pz, py, py + eyeHeight + 0.15f, radius)) px = nextX else pvx = 0f
        val nextZ = Math3D.clamp(pz + pvz * dt, -33.2f, 29.2f)
        if (!collidesWorld(px, nextZ, py, py + eyeHeight + 0.15f, radius)) pz = nextZ else pvz = 0f

        py += pvy * dt
        if (py <= 0f) {
            py = 0f
            pvy = 0f
            onGround = true
        }

        // Camera head bob & surface-aware footsteps
        val horizSpeed = sqrt(pvx * pvx + pvz * pvz)
        if (moving && onGround && horizSpeed > 0.6f) {
            bobPhase += dt * (if (sprinting) 13.5f else 9.2f)
            bobAmt = Math3D.smoothApproach(bobAmt, if (sprinting) 1.0f else 0.55f, 10f, dt)
            stepTimer -= dt
            if (stepTimer <= 0f) {
                stepTimer = if (sprinting) 0.30f else if (input.crouchToggle) 0.56f else 0.42f
                val wet = world.puddles.any { abs(px - it.x) < it.sx * 0.5f && abs(pz - it.z) < it.sz * 0.5f }
                audio.playFootstep(wet, world.isInsideBunker(px, py + 1f, pz))
            }
        } else {
            bobAmt = Math3D.smoothApproach(bobAmt, 0f, 8f, dt)
        }

        // Dynamic FOV + ADS zoom + sprint FOV kick
        val targetAds = if (input.adsHeld && reloadTimer <= 0f && !sprinting) 1f else 0f
        adsBlend = Math3D.smoothApproach(adsBlend, targetAds, 14f, dt)
        val adsFov = (activeWeapon.adsFov - loadout.attachment.fovBonus).coerceAtLeast(18f)
        val sprintFovAdd = if (sprinting) 7.5f else 0f
        val targetFov = Math3D.lerp(settings.baseFov + sprintFovAdd, adsFov, adsBlend) + fovKick
        currentFov = Math3D.smoothApproach(currentFov, targetFov, 15f, dt)

        // Motion blur intensity scales with turning speed + sprint + shake
        val targetBlur = if (settings.motionBlurEnabled) {
            ((turnSpeedDeg - 95f) / 260f).coerceIn(0f, 0.7f) + (if (sprinting) 0.22f else 0f) + shakeAmt * 0.35f
        } else 0f
        motionBlurAmt = Math3D.smoothApproach(motionBlurAmt, targetBlur.coerceIn(0f, 1f), 10f, dt)

        // Health auto-regen after avoiding damage
        if (regenDelay > 0f) {
            regenDelay -= dt
        } else if (health < maxHealth) {
            health = min(maxHealth, health + dt * 11f)
        }
    }

    private fun updateWeapon(dt: Float) {
        fireCooldown = max(0f, fireCooldown - dt)
        weaponKickZ = Math3D.smoothApproach(weaponKickZ, 0f, 18f, dt)
        playerMuzzleFlash = max(0f, playerMuzzleFlash - dt * 16f)
        swapAnim = max(0f, swapAnim - dt * 3.8f)
        meleeTimer = max(0f, meleeTimer - dt * 3.2f)
        inspectTimer = max(0f, inspectTimer - dt)

        if (input.consumeSwap() && swapAnim <= 0.05f) {
            activeSlot = 1 - activeSlot
            activeWeapon = if (activeSlot == 0) loadout.primaryWeapon else loadout.secondaryWeapon
            reloadTimer = 0f
            inspectTimer = 0f
            swapAnim = 1.0f
            audio.playReload()
        }

        if (input.consumeInspect() && reloadTimer <= 0f && !input.fireHeld && !input.adsHeld) {
            inspectTimer = 2.1f
            audio.playReload()
        }

        if (input.consumeMelee() && meleeTimer <= 0.01f) {
            meleeTimer = 1.0f
            performMeleeBash()
        }

        if (input.consumeGrenade() && grenadesLeft > 0) {
            throwGrenade()
        }

        if (input.consumeReload() && reloadTimer <= 0f && magAmmo[activeSlot] < activeWeapon.magSize && reserveAmmo[activeSlot] > 0) {
            reloadTimer = activeWeapon.reloadTimeSec
            inspectTimer = 0f
            audio.playReload()
        }

        if (reloadTimer > 0f) {
            reloadTimer -= dt
            if (reloadTimer <= 0f) {
                val need = activeWeapon.magSize - magAmmo[activeSlot]
                val take = min(need, reserveAmmo[activeSlot])
                magAmmo[activeSlot] += take
                reserveAmmo[activeSlot] -= take
            }
            targetLocked = false
            return
        }

        // Decay streak banners & multi-kill timer
        streakAlpha = max(0f, streakAlpha - dt * 0.75f)
        if (multiKillTimer > 0f) {
            multiKillTimer -= dt
            if (multiKillTimer <= 0f) multiKillCount = 0
        }

        // Check enemy crosshair lock for smart reticle feedback & optional auto-fire
        targetLocked = checkCrosshairTargetLock()

        val shouldFire = input.fireHeld || (settings.autoFireOnTarget && targetLocked)
        if (shouldFire && fireCooldown <= 0f && swapAnim < 0.25f) {
            if (magAmmo[activeSlot] > 0) {
                firePlayerWeapon()
            } else if (reserveAmmo[activeSlot] > 0) {
                reloadTimer = activeWeapon.reloadTimeSec
                audio.playReload()
            }
        }
    }

    private fun checkCrosshairTargetLock(): Boolean {
        val ox = getCameraX()
        val oy = getCameraY()
        val oz = getCameraZ()
        val yr = Math3D.degToRad(yawDeg)
        val pr = Math3D.degToRad(pitchDeg)
        val cp = cos(pr)
        val dx = sin(yr) * cp
        val dy = sin(pr)
        val dz = -cos(yr) * cp
        for (s in soldiers) {
            if (!s.alive || !s.isEnemy) continue
            val crouchDrop = s.crouchBlend * 0.42f
            val dist = Math3D.raySphere(ox, oy, oz, dx, dy, dz, s.x, s.y + 1.15f - crouchDrop, s.z, 0.52f, activeWeapon.range)
            if (dist > 0.3f && hasLineOfSight(ox, oy, oz, s.x, s.y + 1.25f - crouchDrop, s.z)) {
                return true
            }
        }
        return false
    }

    private fun firePlayerWeapon() {
        magAmmo[activeSlot]--
        shotsFired++
        fireCooldown = 60f / activeWeapon.fireRateRpm
        inspectTimer = 0f
        weaponKickZ = if (activeWeapon.isSniper) 1.45f else 0.72f
        playerMuzzleFlash = 1.0f
        fovKick += if (activeWeapon.isSniper) 3.8f else 0.9f
        shakeAmt = min(1.0f, shakeAmt + if (activeWeapon.isSniper) 0.55f else 0.14f)

        val indoor = world.isInsideBunker(px, py + eyeHeight, pz)
        audio.playWeaponFire(activeWeapon, 0f, 1.0f, indoor)

        val camX = getCameraX()
        val camY = getCameraY()
        val camZ = getCameraZ()
        val spread = Math3D.lerp(activeWeapon.spreadHip, activeWeapon.spreadAds, adsBlend)
        val yawRad = Math3D.degToRad(yawDeg + recoilYaw)
        val pitchRad = Math3D.degToRad(pitchDeg + recoilPitch)
        val cosP = cos(pitchRad)
        var dx = sin(yawRad) * cosP + (Random.nextFloat() - 0.5f) * spread
        var dy = sin(pitchRad) + (Random.nextFloat() - 0.5f) * spread
        var dz = -cos(yawRad) * cosP + (Random.nextFloat() - 0.5f) * spread
        val invLen = 1f / sqrt(dx * dx + dy * dy + dz * dz)
        dx *= invLen; dy *= invLen; dz *= invLen

        // Apply crisp authentic recoil climb
        recoilPitch = (recoilPitch + activeWeapon.recoilPitch * (if (adsBlend > 0.5f) 0.68f else 1f)).coerceAtMost(9.5f)
        recoilYaw += (Random.nextFloat() - 0.5f) * activeWeapon.recoilYaw * 2f

        // Muzzle light flash + smoke puff + brass shell ejection
        val mzX = camX + dx * 0.9f + cos(yawRad) * 0.18f
        val mzY = camY + dy * 0.9f - 0.14f
        val mzZ = camZ + dz * 0.9f + sin(yawRad) * 0.18f
        addFlash(mzX, mzY, mzZ, 11f, 1.0f, 0.78f, 0.38f, 4.4f, 0.06f)
        spawnParticle(ParticleKind.SMOKE, mzX, mzY, mzZ, dx * 0.8f, 0.55f, dz * 0.8f, 0.25f, 0.25f, 0.75f, 0.72f, 0.68f, 0.28f, 0.45f, -0.3f)
        // Brass casing spark
        spawnParticle(ParticleKind.SPARK, camX + cos(yawRad) * 0.28f, camY - 0.18f, camZ + sin(yawRad) * 0.28f,
            cos(yawRad) * 2.2f, 1.4f, sin(yawRad) * 2.2f, 0.05f, 0.09f, 1.0f, 0.82f, 0.32f, 0.95f, 0.38f, -9.8f)

        // Ballistic Raycast: check enemy soldiers first, then destructible props, then walls
        castBulletRay(camX, camY, camZ, dx, dy, dz, activeWeapon.range, activeWeapon.damage, activeWeapon.headshotMult, true, activeWeapon.displayName, mzX, mzY, mzZ)
    }

    private fun performMeleeBash() {
        val cx = getCameraX()
        val cy = getCameraY()
        val cz = getCameraZ()
        val yawRad = Math3D.degToRad(yawDeg)
        val fx = sin(yawRad)
        val fz = -cos(yawRad)
        shakeAmt = min(1f, shakeAmt + 0.32f)
        audio.playMeleeThud()
        for (s in soldiers) {
            if (!s.alive || !s.isEnemy) continue
            val dx = s.x - cx
            val dz = s.z - cz
            val dist = sqrt(dx * dx + dz * dz)
            if (dist < 2.6f) {
                val dot = (dx * fx + dz * fz) / max(dist, 0.01f)
                if (dot > 0.45f) {
                    damageSoldier(s, 110f, false, true, "MELEE BASH", fx, fz)
                    audio.playHit(true)
                    break
                }
            }
        }
    }

    private fun throwGrenade() {
        grenadesLeft--
        val yawRad = Math3D.degToRad(yawDeg)
        val pitchRad = Math3D.degToRad(pitchDeg + 14f)
        val speed = 15.5f
        grenades.add(
            GrenadeEntity(
                x = getCameraX() + sin(yawRad) * 0.5f,
                y = getCameraY() - 0.1f,
                z = getCameraZ() - cos(yawRad) * 0.5f,
                vx = sin(yawRad) * cos(pitchRad) * speed,
                vy = sin(pitchRad) * speed + 2.2f,
                vz = -cos(yawRad) * cos(pitchRad) * speed
            )
        )
        audio.playReload()
    }

    private fun updateGrenades(dt: Float) {
        val iter = grenades.iterator()
        while (iter.hasNext()) {
            val g = iter.next()
            g.fuse -= dt
            g.vy -= 14.5f * dt
            val nx = g.x + g.vx * dt
            val nz = g.z + g.vz * dt
            val ny = g.y + g.vy * dt
            if (ny < 0.15f) {
                g.y = 0.15f
                if (abs(g.vy) > 1.2f) {
                    audio.playGrenadeBounce(g.x, g.z, px, pz, yawDeg)
                }
                g.vy = -g.vy * 0.36f
                g.vx *= 0.65f
                g.vz *= 0.65f
            } else {
                g.y = ny
            }
            if (collidesWorld(nx, g.z, g.y - 0.1f, g.y + 0.1f, 0.18f)) {
                g.vx = -g.vx * 0.45f
            } else g.x = nx
            if (collidesWorld(g.x, nz, g.y - 0.1f, g.y + 0.1f, 0.18f)) {
                g.vz = -g.vz * 0.45f
            } else g.z = nz

            // Trailing fuse spark
            spawnParticle(ParticleKind.SPARK, g.x, g.y + 0.12f, g.z, (Random.nextFloat() - 0.5f) * 1.5f, 1.5f, (Random.nextFloat() - 0.5f) * 1.5f, 0.08f, 0.08f, 1f, 0.65f, 0.2f, 0.9f, 0.16f, -4f)

            if (g.fuse <= 0f) {
                triggerExplosion(g.x, g.y, g.z, 9.2f, 155f, true)
                iter.remove()
            }
        }
    }

    private fun triggerExplosion(ex: Float, ey: Float, ez: Float, radius: Float, maxDmg: Float, fromPlayer: Boolean) {
        audio.playExplosion(ex, ez, px, pz, yawDeg, world.isInsideBunker(px, py + 1f, pz))
        val distToPlayer = sqrt((px - ex) * (px - ex) + (pz - ez) * (pz - ez))
        if (distToPlayer < 24f) {
            val punch = (1f - distToPlayer / 24f)
            shakeAmt = min(1.4f, shakeAmt + punch * 1.1f)
            fovKick += punch * 4.5f
            hitAberration = min(1f, hitAberration + punch * 0.85f)
        }
        addFlash(ex, ey + 1.2f, ez, 24f, 1.0f, 0.58f, 0.18f, 11.5f, 0.42f)
        addDecal(ex, 0.04f, ez, 0f, 1f, 0f, 3.6f, 2) // scorch mark

        // Fireball + smoke + debris burst
        for (i in 0 until 24) {
            val ang = Random.nextFloat() * 6.283f
            val spd = 2.0f + Random.nextFloat() * 8.5f
            spawnParticle(
                ParticleKind.FIRE, ex, ey + 0.5f, ez,
                cos(ang) * spd, 2.0f + Random.nextFloat() * 6.5f, sin(ang) * spd,
                1.4f + Random.nextFloat() * 1.4f, 1.4f + Random.nextFloat() * 1.4f,
                1.0f, 0.55f + Random.nextFloat() * 0.35f, 0.14f, 0.95f,
                0.35f + Random.nextFloat() * 0.35f, -1.5f
            )
        }
        for (i in 0 until 18) {
            val ang = Random.nextFloat() * 6.283f
            val spd = 1.0f + Random.nextFloat() * 4.0f
            spawnParticle(
                ParticleKind.SMOKE, ex, ey + 0.8f, ez,
                cos(ang) * spd, 2.4f + Random.nextFloat() * 3.8f, sin(ang) * spd,
                2.2f + Random.nextFloat() * 1.5f, 2.2f + Random.nextFloat() * 1.5f,
                0.18f, 0.17f, 0.16f, 0.78f,
                1.4f + Random.nextFloat() * 1.2f, 0.8f
            )
        }
        for (i in 0 until 20) {
            val ang = Random.nextFloat() * 6.283f
            val spd = 5.0f + Random.nextFloat() * 11.0f
            spawnParticle(
                ParticleKind.SPARK, ex, ey + 0.6f, ez,
                cos(ang) * spd, 4.0f + Random.nextFloat() * 9.0f, sin(ang) * spd,
                0.12f, 0.24f, 1.0f, 0.78f, 0.32f, 1.0f,
                0.55f + Random.nextFloat() * 0.4f, -12f
            )
        }

        // Blast damage to soldiers with ragdoll launch
        for (s in soldiers) {
            if (!s.alive) continue
            val dx = s.x - ex
            val dz = s.z - ez
            val d = sqrt(dx * dx + dz * dz)
            if (d < radius) {
                val factor = 1f - d / radius
                val dirX = dx / max(d, 0.05f)
                val dirZ = dz / max(d, 0.05f)
                damageSoldier(s, maxDmg * factor, false, fromPlayer, "EXPLOSION", dirX * 2.2f, dirZ * 2.2f)
            }
        }

        // Player blast damage
        if (distToPlayer < radius * 0.82f) {
            val dmg = (1f - distToPlayer / (radius * 0.82f)) * 55f
            damagePlayer(dmg, ex, ez)
        }

        // Chain-reaction destructible props
        for (b in world.blocks) {
            if (!b.alive || b.propKind == PropKind.STATIC) continue
            val d = sqrt((b.x - ex) * (b.x - ex) + (b.z - ez) * (b.z - ez))
            if (d < radius * 0.75f && d > 0.2f) {
                damageBlock(b, maxDmg * (1f - d / radius), fromPlayer)
            }
        }
    }

    private fun castBulletRay(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        maxDist: Float,
        baseDamage: Float,
        headshotMult: Float,
        fromPlayer: Boolean,
        weaponName: String,
        tracerStartX: Float, tracerStartY: Float, tracerStartZ: Float
    ) {
        var bestT = maxDist
        var hitBlock: WorldBlock? = null
        val blockNormal = Vec3(0f, 1f, 0f)
        val tmpNorm = Vec3(0f, 1f, 0f)

        // Check world geometry & destructibles
        for (b in world.blocks) {
            if (!b.alive || !b.collides) continue
            val t = b.aabb.rayIntersect(ox, oy, oz, dx, dy, dz, bestT, tmpNorm)
            if (t > 0.05f && t < bestT) {
                bestT = t
                hitBlock = b
                blockNormal.set(tmpNorm)
            }
        }

        // Check ground plane y=0
        if (dy < -0.001f) {
            val gt = -oy / dy
            if (gt > 0.05f && gt < bestT) {
                bestT = gt
                hitBlock = null
                blockNormal.set(0f, 1f, 0f)
            }
        }

        // Check soldiers (head + torso spheres)
        var hitSoldier: SoldierEntity? = null
        var isHeadshot = false
        for (s in soldiers) {
            if (!s.alive) continue
            if (fromPlayer && !s.isEnemy) continue
            val leanOff = s.leanAmount * 0.28f
            val rYaw = Math3D.degToRad(s.yawDeg)
            val lx = cos(rYaw) * leanOff
            val lz = sin(rYaw) * leanOff
            val crouchDrop = s.crouchBlend * 0.45f
            val headY = s.y + 1.56f - crouchDrop
            val bodyY = s.y + 1.02f - crouchDrop

            val th = Math3D.raySphere(ox, oy, oz, dx, dy, dz, s.x + lx, headY, s.z + lz, 0.25f, bestT)
            if (th > 0f && th < bestT) {
                bestT = th
                hitSoldier = s
                isHeadshot = true
            } else {
                val tb = Math3D.raySphere(ox, oy, oz, dx, dy, dz, s.x + lx, bodyY, s.z + lz, 0.42f, bestT)
                if (tb > 0f && tb < bestT) {
                    bestT = tb
                    hitSoldier = s
                    isHeadshot = false
                }
            }
        }

        val hitX = ox + dx * bestT
        val hitY = oy + dy * bestT
        val hitZ = oz + dz * bestT

        // Crisp luminous tracer streak along flight path
        val tracerSteps = if (bestT > 4f) 3 else 1
        for (i in 1..tracerSteps) {
            val f = i.toFloat() / (tracerSteps + 1)
            val tx = Math3D.lerp(tracerStartX, hitX, f)
            val ty = Math3D.lerp(tracerStartY, hitY, f)
            val tz = Math3D.lerp(tracerStartZ, hitZ, f)
            spawnParticle(ParticleKind.TRACER, tx, ty, tz, dx * 24f, dy * 24f, dz * 24f, 0.05f, 0.52f, 1.0f, 0.85f, 0.42f, 0.92f, 0.06f, 0f)
        }

        if (hitSoldier != null) {
            val dmg = if (isHeadshot) baseDamage * headshotMult else baseDamage
            damageSoldier(hitSoldier, dmg, isHeadshot, fromPlayer, weaponName, dx, dz)
            // Controlled dark crimson blood mist burst + ground splatter decal
            val burstCount = if (isHeadshot) 12 else 7
            for (i in 0 until burstCount) {
                spawnParticle(
                    ParticleKind.BLOOD, hitX, hitY, hitZ,
                    dx * -1.2f + (Random.nextFloat() - 0.5f) * 3.2f,
                    0.8f + Random.nextFloat() * 2.2f,
                    dz * -1.2f + (Random.nextFloat() - 0.5f) * 3.2f,
                    0.18f + Random.nextFloat() * 0.16f, 0.18f + Random.nextFloat() * 0.16f,
                    0.46f, 0.03f, 0.03f, 0.86f,
                    0.32f + Random.nextFloat() * 0.25f, -7.5f
                )
            }
            addDecal(hitSoldier.x + (Random.nextFloat() - 0.5f) * 0.7f, 0.035f, hitSoldier.z + (Random.nextFloat() - 0.5f) * 0.7f, 0f, 1f, 0f, 0.85f + Random.nextFloat() * 0.45f, 0)
        } else if (hitBlock != null) {
            // Wall chip decal + concrete dust/sparks
            addDecal(hitX + blockNormal.x * 0.02f, hitY + blockNormal.y * 0.02f, hitZ + blockNormal.z * 0.02f, blockNormal.x, blockNormal.y, blockNormal.z, 0.26f, 1)
            val isWood = hitBlock.propKind == PropKind.DESTRUCTIBLE_CRATE
            val isMetal = hitBlock.material == MaterialId.METAL_ARMOR || hitBlock.material == MaterialId.GUNMETAL || hitBlock.propKind == PropKind.EXPLOSIVE_BARREL
            for (i in 0 until 5) {
                val pKind = if (isMetal) ParticleKind.SPARK else ParticleKind.DUST
                spawnParticle(
                    pKind, hitX, hitY, hitZ,
                    blockNormal.x * 2.5f + (Random.nextFloat() - 0.5f) * 2.8f,
                    blockNormal.y * 2.5f + 0.8f + Random.nextFloat() * 1.8f,
                    blockNormal.z * 2.5f + (Random.nextFloat() - 0.5f) * 2.8f,
                    if (isMetal) 0.08f else 0.28f, if (isMetal) 0.14f else 0.28f,
                    if (isMetal) 1.0f else if (isWood) 0.62f else 0.66f,
                    if (isMetal) 0.76f else if (isWood) 0.44f else 0.62f,
                    if (isMetal) 0.30f else if (isWood) 0.26f else 0.55f,
                    0.82f, 0.32f + Random.nextFloat() * 0.25f, if (isMetal) -9f else -2f
                )
            }
            if (hitBlock.propKind != PropKind.STATIC) {
                damageBlock(hitBlock, baseDamage, fromPlayer)
            }
        }
    }

    private fun damageBlock(b: WorldBlock, dmg: Float, fromPlayer: Boolean) {
        if (!b.alive) return
        b.hp -= dmg
        if (b.hp <= 0f) {
            b.alive = false
            if (b.propKind == PropKind.EXPLOSIVE_BARREL) {
                triggerExplosion(b.x, b.y, b.z, 8.8f, 145f, fromPlayer)
            } else if (b.propKind == PropKind.DESTRUCTIBLE_CRATE) {
                audio.playWoodShatter(b.x, b.z, px, pz, yawDeg)
                for (i in 0 until 14) {
                    spawnParticle(
                        ParticleKind.DEBRIS, b.x, b.y + 0.2f, b.z,
                        (Random.nextFloat() - 0.5f) * 7f, 2f + Random.nextFloat() * 5f, (Random.nextFloat() - 0.5f) * 7f,
                        0.22f, 0.14f, 0.58f, 0.41f, 0.22f, 0.95f,
                        0.65f + Random.nextFloat() * 0.4f, -11f
                    )
                }
            }
        }
    }

    private fun damageSoldier(
        s: SoldierEntity,
        dmg: Float,
        isHeadshot: Boolean,
        fromPlayer: Boolean,
        weaponName: String,
        dirX: Float,
        dirZ: Float
    ) {
        if (!s.alive) return
        s.hp -= dmg
        s.hitFlinch = 1.0f
        s.alertLevel = 1.0f
        if (fromPlayer) {
            shotsHit++
            hitMarkerAlpha = 1.0f
            hitMarkerHeadshot = isHeadshot
            hitMarkerKill = s.hp <= 0f
            audio.playHit(isHeadshot)
        }
        if (s.hp <= 0f) {
            s.alive = false
            s.deathTimer = 0f
            s.respawnTimer = 4.2f
            // Ragdoll impulse knockback + angular tumble
            s.vx = dirX * (4.6f + Random.nextFloat() * 2.5f)
            s.vy = 2.6f + Random.nextFloat() * 1.8f
            s.vz = dirZ * (4.6f + Random.nextFloat() * 2.5f)
            s.ragdollAngVelP = (if (Random.nextBoolean()) 1f else -1f) * (220f + Random.nextFloat() * 120f)
            s.ragdollAngVelR = (Random.nextFloat() - 0.5f) * 180f

            if (s.isEnemy) {
                scoreAlly++
                if (fromPlayer) {
                    kills++
                    currentStreak++
                    if (currentStreak > bestStreak) bestStreak = currentStreak
                    multiKillCount++
                    multiKillTimer = 4.2f
                    if (isHeadshot) headshots++
                    streakBanner = when {
                        multiKillCount >= 4 -> "QUAD KILL!"
                        multiKillCount == 3 -> "TRIPLE KILL!"
                        multiKillCount == 2 -> "DOUBLE KILL!"
                        currentStreak >= 5 -> "UNSTOPPABLE x$currentStreak"
                        isHeadshot -> "HEADSHOT!"
                        else -> ""
                    }
                    if (streakBanner.isNotEmpty()) {
                        streakAlpha = 1.0f
                        if (multiKillCount >= 2 || currentStreak >= 5) audio.playStreakChime()
                    }
                    addKillFeed(loadout.operator.callsign, s.callsign, weaponName, isHeadshot, true)
                } else {
                    addKillFeed("SQUAD", s.callsign, weaponName, isHeadshot, true)
                }
            } else {
                scoreEnemy++
                addKillFeed("HOSTILE", s.callsign, weaponName, isHeadshot, false)
            }
        }
    }

    private fun damagePlayer(dmg: Float, srcX: Float, srcZ: Float) {
        if (matchResult != MatchResult.ACTIVE) return
        val effectiveDmg = dmg * difficulty.enemyDamageMult
        if (armor > 0f) {
            val absorbed = min(armor, effectiveDmg * 0.55f)
            armor -= absorbed
            health -= (effectiveDmg - absorbed)
        } else {
            health -= effectiveDmg
        }
        regenDelay = 4.2f
        damageFlashAlpha = min(1f, damageFlashAlpha + 0.65f)
        shakeAmt = min(1.0f, shakeAmt + 0.25f)
        hitAberration = min(0.8f, hitAberration + 0.45f)
        val dx = srcX - px
        val dz = srcZ - pz
        val worldAngle = atan2(dx, -dz)
        damageAngleRad = worldAngle - Math3D.degToRad(yawDeg)

        if (health <= 0f) {
            health = 0f
            deaths++
            currentStreak = 0
            scoreEnemy++
            if (mode == GameMode.TDM) {
                // Respawn player quickly in TDM
                px = 0f; pz = 21f; py = 0f; health = maxHealth; armor = maxArmor
                triggerRadioCallout("HQ", "Back on station. Stay sharp!", false)
            } else {
                matchResult = MatchResult.DEFEAT
            }
        }
    }

    private fun updateSoldiers(dt: Float) {
        for (s in soldiers) {
            if (!s.alive) {
                // Update ragdoll physics tumble & settle
                s.deathTimer += dt
                s.vy -= 14.5f * dt
                s.x += s.vx * dt
                s.z += s.vz * dt
                s.y += s.vy * dt
                if (s.y <= 0f) {
                    s.y = 0f
                    s.vy = -s.vy * 0.22f
                    s.vx *= 0.72f
                    s.vz *= 0.72f
                }
                s.ragdollPitch = Math3D.clamp(s.ragdollPitch + s.ragdollAngVelP * dt, -86f, 86f)
                s.ragdollRoll = Math3D.clamp(s.ragdollRoll + s.ragdollAngVelR * dt, -35f, 35f)
                s.ragdollAngVelP *= 0.90f
                s.ragdollAngVelR *= 0.90f

                if (mode == GameMode.TDM) {
                    s.respawnTimer -= dt
                    if (s.respawnTimer <= 0f) {
                        val sp = if (s.isEnemy) world.enemySpawns.random() else world.allySpawns.random()
                        s.x = sp.x; s.y = 0f; s.z = sp.z
                        s.vx = 0f; s.vy = 0f; s.vz = 0f
                        s.ragdollPitch = 0f; s.ragdollRoll = 0f
                        s.hp = s.maxHp; s.alive = true
                    }
                }
                continue
            }

            s.hitFlinch = max(0f, s.hitFlinch - dt * 5.2f)
            s.muzzleFlash = max(0f, s.muzzleFlash - dt * 14f)
            s.fireCooldown = max(0f, s.fireCooldown - dt)
            s.stateTimer -= dt

            // Target selection: nearest visible opponent
            var targetX = px
            var targetY = py + eyeHeight * 0.72f
            var targetZ = pz
            var bestDist = if (s.isEnemy) sqrt((px - s.x) * (px - s.x) + (pz - s.z) * (pz - s.z)) else 999f
            var targetSoldier: SoldierEntity? = null

            for (other in soldiers) {
                if (!other.alive || other.isEnemy == s.isEnemy) continue
                val d = sqrt((other.x - s.x) * (other.x - s.x) + (other.z - s.z) * (other.z - s.z))
                if (d < bestDist) {
                    bestDist = d
                    targetX = other.x
                    targetY = other.y + 1.25f
                    targetZ = other.z
                    targetSoldier = other
                }
            }

            val hasLoS = bestDist < 42f && hasLineOfSight(s.x, 1.45f, s.z, targetX, targetY, targetZ)
            val dx = targetX - s.x
            val dz = targetZ - s.z
            val desiredYaw = Math3D.radToDeg(atan2(dx, -dz))
            s.yawDeg += Math3D.normalizeAngleDeg(desiredYaw - s.yawDeg) * min(1f, dt * 6.5f)

            // Tactical cover/flank AI movement
            if (s.stateTimer <= 0f) {
                s.stateTimer = 1.6f + Random.nextFloat() * 1.8f
                s.strafeDir = if (Random.nextBoolean()) 1f else -1f
                if (hasLoS && Random.nextFloat() < 0.45f) {
                    // Lean peek Left/Right around cover
                    s.leanAmount = s.strafeDir
                    s.crouchBlend = if (Random.nextFloat() < 0.35f) 1f else 0f
                } else {
                    s.leanAmount = 0f
                    s.crouchBlend = 0f
                }
                val spot = world.coverSpots.random()
                s.coverTargetX = spot.x
                s.coverTargetZ = spot.z
            }

            val yawRad = Math3D.degToRad(s.yawDeg)
            var moveX = 0f
            var moveZ = 0f
            val moveSpd = if (s.isEnemy) 3.1f else 3.6f
            if (!hasLoS) {
                val tx = if (bestDist < 120f && s.isEnemy) targetX else s.coverTargetX
                val tz = if (bestDist < 120f && s.isEnemy) targetZ else s.coverTargetZ
                val mdx = tx - s.x
                val mdz = tz - s.z
                val md = sqrt(mdx * mdx + mdz * mdz)
                if (md > 1.8f) {
                    moveX = (mdx / md) * moveSpd
                    moveZ = (mdz / md) * moveSpd
                }
            } else if (bestDist < 9f) {
                // Strafe / backpedal tactically
                moveX = cos(yawRad) * s.strafeDir * moveSpd * 0.72f - sin(yawRad) * 0.8f
                moveZ = sin(yawRad) * s.strafeDir * moveSpd * 0.72f + cos(yawRad) * 0.8f
            } else if (bestDist > 22f) {
                moveX = sin(yawRad) * moveSpd * 0.75f + cos(yawRad) * s.strafeDir * 1.1f
                moveZ = -cos(yawRad) * moveSpd * 0.75f + sin(yawRad) * s.strafeDir * 1.1f
            } else {
                // Tactical flank strafe
                moveX = cos(yawRad) * s.strafeDir * moveSpd * 0.55f
                moveZ = sin(yawRad) * s.strafeDir * moveSpd * 0.55f
            }

            val nx = Math3D.clamp(s.x + moveX * dt, -31.5f, 31.5f)
            val nz = Math3D.clamp(s.z + moveZ * dt, -32.5f, 28.5f)
            if (!collidesWorld(nx, s.z, 0f, 1.7f, 0.45f)) s.x = nx
            if (!collidesWorld(s.x, nz, 0f, 1.7f, 0.45f)) s.z = nz
            val speed = sqrt(moveX * moveX + moveZ * moveZ)
            if (speed > 0.4f) s.walkPhase += dt * (4.8f + speed * 1.4f)

            // Fire when target is visible
            if (hasLoS && s.fireCooldown <= 0f) {
                s.fireCooldown = if (s.isEnemy) {
                    difficulty.enemyReactionSec + Random.nextFloat() * 0.55f
                } else {
                    0.42f + Random.nextFloat() * 0.35f
                }
                s.muzzleFlash = 1.0f
                val mx = s.x + sin(yawRad) * 0.55f
                val my = s.y + 1.32f - s.crouchBlend * 0.4f
                val mz = s.z - cos(yawRad) * 0.55f
                audio.playSpatialShot(s.weapon, mx, mz, px, pz, yawDeg, world.isInsideBunker(px, py + 1f, pz))
                addFlash(mx, my, mz, 9f, 1.0f, 0.72f, 0.30f, 3.2f, 0.05f)

                val fdx = targetX - mx
                val fdy = targetY - my
                val fdz = targetZ - mz
                val fd = max(sqrt(fdx * fdx + fdy * fdy + fdz * fdz), 0.1f)
                spawnParticle(ParticleKind.TRACER, mx + fdx / fd * 2.5f, my + fdy / fd * 2.5f, mz + fdz / fd * 2.5f,
                    (fdx / fd) * 26f, (fdy / fd) * 26f, (fdz / fd) * 26f, 0.05f, 0.48f,
                    if (s.isEnemy) 1.0f else 0.45f, if (s.isEnemy) 0.42f else 0.85f, if (s.isEnemy) 0.25f else 1.0f,
                    0.9f, 0.08f, 0f)

                if (s.isEnemy && targetSoldier == null) {
                    val acc = difficulty.enemyAccuracy * (1f - (bestDist / 50f).coerceIn(0f, 0.5f))
                    if (Random.nextFloat() < acc) {
                        damagePlayer(if (s.weapon == WeaponId.M2010) 24f else 10f, s.x, s.z)
                    }
                } else if (targetSoldier != null) {
                    val hitChance = if (s.isEnemy) 0.35f else 0.48f
                    if (Random.nextFloat() < hitChance) {
                        damageSoldier(targetSoldier, if (s.isEnemy) 12f else 16f, false, false, s.weapon.displayName, fdx / fd, fdz / fd)
                    }
                }
            }
        }
    }

    private fun updateObjectives(dt: Float) {
        val zone = world.objectiveZones[objectiveIndex.coerceIn(0, world.objectiveZones.lastIndex)]
        val dist = sqrt((px - zone.x) * (px - zone.x) + (pz - zone.z) * (pz - zone.z))
        val aliveEnemies = soldiers.count { it.isEnemy && it.alive }

        when (mode) {
            GameMode.CAMPAIGN -> {
                if (objectiveIndex < 2) {
                    canInteract = dist < 4.5f
                    if (canInteract && (input.interactHeld || dist < 2.6f)) {
                        objectiveProgress = min(1f, objectiveProgress + dt * 0.42f)
                        if (objectiveProgress >= 1f) {
                            objectiveIndex++
                            objectiveProgress = 0f
                            armor = min(maxArmor, armor + 25f)
                            audio.playRadioBeep()
                            updateObjectiveText()
                            triggerRadioCallout("SGT. MAYA VANCE", "Relay secured! Advance to next sector.", true)
                            if (aliveEnemies < 3) spawnEnemyWave(3)
                        }
                    }
                } else {
                    canInteract = false
                    if (aliveEnemies == 0) matchResult = MatchResult.VICTORY
                }
            }
            GameMode.TDM -> {
                canInteract = false
                if (scoreAlly >= targetScore) matchResult = MatchResult.VICTORY
                else if (scoreEnemy >= targetScore) matchResult = MatchResult.DEFEAT
                objectiveText = "TDM  ALLY $scoreAlly — $scoreEnemy HOSTILE"
            }
            GameMode.SND -> {
                canInteract = dist < 4.5f && objectiveProgress < 1f
                if (canInteract && (input.interactHeld || dist < 2.4f)) {
                    objectiveProgress = min(1f, objectiveProgress + dt * 0.45f)
                    if (objectiveProgress >= 1f) {
                        audio.playRadioBeep()
                        triggerRadioCallout("HQ", "Charge planted! Hold until detonation.", false)
                    }
                }
                if (aliveEnemies == 0 || objectiveProgress >= 1f) {
                    matchResult = MatchResult.VICTORY
                }
            }
            GameMode.SURVIVAL -> {
                canInteract = false
                if (aliveEnemies == 0) {
                    wave++
                    health = min(maxHealth, health + 35f)
                    armor = maxArmor
                    grenadesLeft = min(4, grenadesLeft + 1)
                    reserveAmmo[0] = loadout.primaryWeapon.reserveMax
                    spawnEnemyWave(3 + wave)
                    updateObjectiveText()
                    audio.playRadioBeep()
                    triggerRadioCallout("HQ", "Wave $wave inbound! Restocked armor & ammo.", false)
                }
            }
        }
    }

    private fun updateFlashes(dt: Float) {
        val it = flashes.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.life -= dt
            if (f.life <= 0f) it.remove()
        }
    }

    private fun updateParticles(dt: Float) {
        val maxP = settings.quality.maxParticles
        var activeCount = 0
        for (p in particles) {
            if (!p.active) continue
            activeCount++
            if (activeCount > maxP && p.kind == ParticleKind.DUST) {
                p.active = false
                continue
            }
            p.life -= dt
            if (p.life <= 0f) {
                p.active = false
                continue
            }
            p.vy += p.gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
            if (p.y < 0.04f && p.gravity < 0f && p.kind != ParticleKind.RAIN) {
                p.y = 0.04f
                p.vy = -p.vy * 0.25f
                p.vx *= 0.6f
                p.vz *= 0.6f
            }
            if (p.kind == ParticleKind.SMOKE) {
                p.sizeX += dt * 0.65f
                p.sizeY += dt * 0.65f
            }
        }
    }

    private fun updateAmbientEffects(dt: Float) {
        ambientTimer -= dt
        if (ambientTimer > 0f) return
        ambientTimer = 0.045f

        // Burning flare wreck rising smoke & ember sparks
        spawnParticle(ParticleKind.SMOKE, 14.5f + (Random.nextFloat() - 0.5f) * 0.6f, 1.0f, 13.5f + (Random.nextFloat() - 0.5f) * 0.6f,
            (Random.nextFloat() - 0.5f) * 0.6f + 0.4f, 1.5f + Random.nextFloat() * 1.1f, (Random.nextFloat() - 0.5f) * 0.5f,
            0.85f, 0.85f, 0.14f, 0.13f, 0.12f, 0.48f, 2.2f, 0.25f)
        spawnParticle(ParticleKind.FIRE, 14.5f + (Random.nextFloat() - 0.5f) * 0.4f, 0.95f, 13.5f + (Random.nextFloat() - 0.5f) * 0.4f,
            (Random.nextFloat() - 0.5f) * 0.5f, 1.4f + Random.nextFloat() * 0.8f, (Random.nextFloat() - 0.5f) * 0.5f,
            0.55f, 0.72f, 1.0f, 0.52f, 0.12f, 0.88f, 0.42f, 0f)

        // Volumetric floating dust motes around player
        if (settings.volumetricsEnabled) {
            for (i in 0 until 2) {
                spawnParticle(ParticleKind.DUST,
                    px + (Random.nextFloat() - 0.5f) * 26f,
                    0.5f + Random.nextFloat() * 4.5f,
                    pz + (Random.nextFloat() - 0.5f) * 26f,
                    0.35f + Random.nextFloat() * 0.4f, (Random.nextFloat() - 0.5f) * 0.18f, 0.15f,
                    0.12f, 0.12f, weather.sunColor[0], weather.sunColor[1], weather.sunColor[2], 0.26f, 2.6f, 0f)
            }
        }

        // Dynamic rainstorm droplets
        if (weather.rainAmount > 0.2f) {
            for (i in 0 until 10) {
                spawnParticle(ParticleKind.RAIN,
                    px + (Random.nextFloat() - 0.5f) * 28f,
                    8.5f + Random.nextFloat() * 4.0f,
                    pz + (Random.nextFloat() - 0.5f) * 28f,
                    -0.8f, -18f, -0.5f,
                    0.025f, 0.72f, 0.72f, 0.82f, 0.94f, 0.36f, 0.55f, 0f)
            }
        }
    }

    private fun updateKillFeed(dt: Float) {
        var i = killFeed.lastIndex
        while (i >= 0) {
            val updated = killFeed[i].copy(ageSec = killFeed[i].ageSec + dt)
            if (updated.ageSec > 5.5f) {
                killFeed.removeAt(i)
            } else {
                killFeed[i] = updated
            }
            i--
        }
    }

    private fun addKillFeed(killer: String, victim: String, weapon: String, hs: Boolean, friendly: Boolean) {
        killFeed.add(0, KillFeedEntry(nextKillId++, killer, victim, weapon, hs, friendly, 0f))
        if (killFeed.size > 4) killFeed.removeAt(killFeed.lastIndex)
    }

    private fun triggerRadioCallout(speaker: String, text: String, isFemale: Boolean) {
        radioSpeaker = speaker
        radioCallout = text
        radioFemale = isFemale
        radioTimer = 4.2f
    }

    fun addFlash(x: Float, y: Float, z: Float, range: Float, r: Float, g: Float, b: Float, intensity: Float, life: Float) {
        if (flashes.size >= 6) flashes.removeAt(0)
        flashes.add(DynamicFlash(x, y, z, range, r, g, b, intensity, life, life))
    }

    fun spawnParticle(
        kind: ParticleKind, x: Float, y: Float, z: Float,
        vx: Float, vy: Float, vz: Float,
        sx: Float, sy: Float,
        r: Float, g: Float, b: Float, a: Float,
        life: Float, gravity: Float
    ) {
        val p = particles[particleCursor]
        particleCursor = (particleCursor + 1) % particles.size
        p.active = true
        p.kind = kind
        p.x = x; p.y = y; p.z = z
        p.vx = vx; p.vy = vy; p.vz = vz
        p.sizeX = sx; p.sizeY = sy
        p.r = r; p.g = g; p.b = b; p.a = a
        p.life = life; p.maxLife = max(life, 0.01f)
        p.gravity = gravity
    }

    private fun addDecal(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, size: Float, type: Int) {
        if (decals.size >= 64) decals.removeAt(0)
        decals.add(Decal(x, y, z, nx, ny, nz, size, type))
    }

    private fun collidesWorld(x: Float, z: Float, minY: Float, maxY: Float, radius: Float): Boolean {
        for (b in world.blocks) {
            if (!b.alive || !b.collides) continue
            if (b.aabb.intersectsSphereXZ(x, z, radius, minY, maxY)) return true
        }
        return false
    }

    private fun hasLineOfSight(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float): Boolean {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        if (dist < 0.2f) return true
        val inv = 1f / dist
        val ndx = dx * inv; val ndy = dy * inv; val ndz = dz * inv
        for (b in world.blocks) {
            if (!b.alive || !b.collides) continue
            val t = b.aabb.rayIntersect(x0, y0, z0, ndx, ndy, ndz, dist - 0.3f, null)
            if (t > 0.1f && t < dist - 0.3f) return false
        }
        return true
    }

    fun getCameraX(): Float {
        val yawRad = Math3D.degToRad(yawDeg)
        val rightX = cos(yawRad)
        return px + rightX * (leanBlend * 0.42f) + (Random.nextFloat() - 0.5f) * shakeAmt * 0.06f
    }

    fun getCameraY(): Float {
        val bobY = sin(bobPhase) * 0.045f * bobAmt
        return py + eyeHeight + bobY + (Random.nextFloat() - 0.5f) * shakeAmt * 0.05f
    }

    fun getCameraZ(): Float {
        val yawRad = Math3D.degToRad(yawDeg)
        val rightZ = sin(yawRad)
        return pz + rightZ * (leanBlend * 0.42f)
    }

    fun buildHudSnapshot(fps: Int, renderScale: Float): HudSnapshot {
        val yawRad = Math3D.degToRad(yawDeg)
        val cosY = cos(yawRad)
        val sinY = sin(yawRad)
        val radarRange = 36f
        val blips = ArrayList<RadarBlip>(12)
        for (s in soldiers) {
            if (!s.alive) continue
            val dx = s.x - px
            val dz = s.z - pz
            val relX = (dx * cosY + dz * sinY) / radarRange
            val relY = (dx * sinY - dz * cosY) / radarRange
            val len = sqrt(relX * relX + relY * relY)
            val clampScale = if (len > 0.92f) 0.92f / len else 1f
            blips.add(RadarBlip(relX * clampScale, relY * clampScale, s.isEnemy, false, s.gender == SoldierGender.FEMALE))
        }
        // Objective marker on radar
        run {
            val dx = world.objectiveBeaconX - px
            val dz = world.objectiveBeaconZ - pz
            val relX = (dx * cosY + dz * sinY) / radarRange
            val relY = (dx * sinY - dz * cosY) / radarRange
            val len = sqrt(relX * relX + relY * relY)
            val clampScale = if (len > 0.92f) 0.92f / len else 1f
            blips.add(RadarBlip(relX * clampScale, relY * clampScale, false, true, false))
        }

        val grenadeNear = grenades.any { sqrt((it.x - px) * (it.x - px) + (it.z - pz) * (it.z - pz)) < 9f }
        val normalizedHeading = ((yawDeg % 360f) + 360f) % 360f
        return HudSnapshot(
            matchResult = matchResult,
            health = health, maxHealth = maxHealth,
            armor = armor, maxArmor = maxArmor,
            ammoInMag = magAmmo[activeSlot],
            magSize = activeWeapon.magSize,
            reserveAmmo = reserveAmmo[activeSlot],
            weaponName = activeWeapon.displayName,
            weaponId = activeWeapon,
            grenades = grenadesLeft,
            isReloading = reloadTimer > 0f,
            reloadProgress = if (reloadTimer > 0f) 1f - (reloadTimer / activeWeapon.reloadTimeSec).coerceIn(0f, 1f) else 0f,
            isAds = adsBlend > 0.45f,
            isSniperScoped = activeWeapon.isSniper && adsBlend > 0.65f,
            isCrouching = input.crouchToggle,
            isSprinting = input.sprintHeld && input.moveY > 0.35f && !input.adsHeld,
            leanAmount = leanBlend,
            spreadFactor = Math3D.lerp(1f, 0.2f, adsBlend) + (if (input.sprintHeld) 0.5f else 0f) + weaponKickZ * 0.4f,
            hitMarkerAlpha = hitMarkerAlpha,
            hitMarkerKill = hitMarkerKill,
            hitMarkerHeadshot = hitMarkerHeadshot,
            damageFlashAlpha = damageFlashAlpha,
            damageAngleRad = damageAngleRad,
            grenadeWarning = grenadeNear,
            headingDeg = normalizedHeading,
            kills = kills, deaths = deaths, headshots = headshots,
            scoreAlly = scoreAlly, scoreEnemy = scoreEnemy, targetScore = targetScore,
            wave = wave,
            aliveEnemies = soldiers.count { it.isEnemy && it.alive },
            aliveAllies = soldiers.count { !it.isEnemy && it.alive } + 1,
            objectiveText = objectiveText,
            objectiveProgress = objectiveProgress,
            canInteract = canInteract,
            interactPrompt = if (mode == GameMode.SND) "PLANT CHARGE" else "SECURE RELAY",
            modeTitle = mode.title,
            elapsedSec = elapsedMatchSec.toInt(),
            fps = fps,
            renderScalePct = (renderScale * 100f).toInt(),
            indoorEcho = world.isInsideBunker(px, py + eyeHeight, pz),
            radioCallout = radioCallout,
            radioSpeaker = radioSpeaker,
            isFemaleSpeaker = radioFemale,
            blips = blips,
            killFeed = killFeed.toList(),
            streakBanner = streakBanner,
            streakAlpha = streakAlpha,
            bestStreak = bestStreak,
            accuracyPct = if (shotsFired > 0) ((shotsHit * 100f) / shotsFired).toInt().coerceIn(0, 100) else 0,
            targetLocked = targetLocked
        )
    }
}
