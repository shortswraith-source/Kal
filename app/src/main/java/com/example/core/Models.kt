package com.example.core

import androidx.annotation.DrawableRes
import com.example.R

enum class AppScreen {
    MENU,
    DEPLOY,
    ARMORY,
    SETTINGS,
    PLAYING
}

enum class GameMode(val title: String, val shortCode: String, val description: String) {
    CAMPAIGN(
        "CAMPAIGN OPS",
        "CMP",
        "Multi-phase assault: secure comms relays, clear the bunker, eliminate hostile squad with AI teammates."
    ),
    TDM(
        "TEAM DEATHMATCH",
        "TDM",
        "4v4 squad skirmish across the compound. First team to 25 eliminations takes sector control."
    ),
    SND(
        "SEARCH & DESTROY",
        "S&D",
        "Tactical single-life round. Plant the charge at the bunker relay or eliminate every defender."
    ),
    SURVIVAL(
        "SURVIVAL WAVE",
        "SRV",
        "Hold the forward operating base against escalating hostile waves and heavy flanks."
    )
}

enum class WeatherPreset(
    val title: String,
    val sunDir: FloatArray,
    val sunColor: FloatArray,
    val sunIntensity: Float,
    val fogColor: FloatArray,
    val fogDensity: Float,
    val skyTop: FloatArray,
    val skyHorizon: FloatArray,
    val ambientColor: FloatArray,
    val ambientStrength: Float,
    val rainAmount: Float,
    val gradeTint: FloatArray,
    val exposure: Float,
    val isNight: Boolean = false
) {
    DAWN(
        title = "DAWN MIST",
        sunDir = floatArrayOf(0.55f, 0.28f, -0.78f),
        sunColor = floatArrayOf(1.0f, 0.72f, 0.44f),
        sunIntensity = 3.6f,
        fogColor = floatArrayOf(0.60f, 0.49f, 0.42f),
        fogDensity = 0.017f,
        skyTop = floatArrayOf(0.11f, 0.20f, 0.36f),
        skyHorizon = floatArrayOf(0.92f, 0.62f, 0.40f),
        ambientColor = floatArrayOf(0.32f, 0.34f, 0.42f),
        ambientStrength = 0.58f,
        rainAmount = 0.0f,
        gradeTint = floatArrayOf(1.05f, 0.99f, 0.92f),
        exposure = 1.15f
    ),
    DESERT_NOON(
        title = "DESERT NOON",
        sunDir = floatArrayOf(0.35f, 0.78f, -0.52f),
        sunColor = floatArrayOf(1.0f, 0.95f, 0.85f),
        sunIntensity = 4.2f,
        fogColor = floatArrayOf(0.76f, 0.71f, 0.62f),
        fogDensity = 0.011f,
        skyTop = floatArrayOf(0.16f, 0.40f, 0.72f),
        skyHorizon = floatArrayOf(0.84f, 0.80f, 0.70f),
        ambientColor = floatArrayOf(0.45f, 0.48f, 0.55f),
        ambientStrength = 0.65f,
        rainAmount = 0.0f,
        gradeTint = floatArrayOf(1.06f, 1.02f, 0.94f),
        exposure = 1.02f
    ),
    STORM(
        title = "RAIN STORM",
        sunDir = floatArrayOf(-0.40f, 0.48f, -0.78f),
        sunColor = floatArrayOf(0.62f, 0.72f, 0.85f),
        sunIntensity = 1.9f,
        fogColor = floatArrayOf(0.24f, 0.29f, 0.34f),
        fogDensity = 0.025f,
        skyTop = floatArrayOf(0.08f, 0.12f, 0.17f),
        skyHorizon = floatArrayOf(0.28f, 0.34f, 0.40f),
        ambientColor = floatArrayOf(0.24f, 0.30f, 0.36f),
        ambientStrength = 0.60f,
        rainAmount = 1.0f,
        gradeTint = floatArrayOf(0.90f, 0.98f, 1.08f),
        exposure = 1.28f
    ),
    NIGHT_OPS(
        title = "NIGHT OPS",
        sunDir = floatArrayOf(-0.35f, 0.62f, -0.70f),
        sunColor = floatArrayOf(0.45f, 0.62f, 0.95f),
        sunIntensity = 1.25f,
        fogColor = floatArrayOf(0.04f, 0.06f, 0.10f),
        fogDensity = 0.022f,
        skyTop = floatArrayOf(0.01f, 0.02f, 0.05f),
        skyHorizon = floatArrayOf(0.05f, 0.09f, 0.16f),
        ambientColor = floatArrayOf(0.10f, 0.16f, 0.24f),
        ambientStrength = 0.55f,
        rainAmount = 0.0f,
        gradeTint = floatArrayOf(0.88f, 1.02f, 1.15f),
        exposure = 1.55f,
        isNight = true
    )
}

enum class GraphicsQuality(
    val title: String,
    val renderScale: Float,
    val shadowSize: Int,
    val shadowsEnabled: Boolean,
    val reflectionsEnabled: Boolean,
    val bloomEnabled: Boolean,
    val volumetricsEnabled: Boolean,
    val maxParticles: Int
) {
    LOW("LOW", 0.68f, 512, false, false, false, false, 140),
    MEDIUM("MEDIUM", 0.80f, 1024, true, false, true, true, 260),
    HIGH("HIGH", 0.92f, 1024, true, true, true, true, 380),
    ULTRA("ULTRA", 1.00f, 1536, true, true, true, true, 520)
}

enum class Difficulty(
    val title: String,
    val enemyHpMult: Float,
    val enemyDamageMult: Float,
    val enemyAccuracy: Float,
    val enemyReactionSec: Float
) {
    RECRUIT("RECRUIT", 0.78f, 0.62f, 0.34f, 0.85f),
    REGULAR("REGULAR", 1.00f, 0.92f, 0.50f, 0.55f),
    VETERAN("VETERAN", 1.25f, 1.22f, 0.68f, 0.36f)
}

enum class SoldierGender { MALE, FEMALE }

enum class OperatorId(
    val callsign: String,
    val fullName: String,
    val role: String,
    val gender: SoldierGender,
    @DrawableRes val portraitRes: Int
) {
    MAYA(
        "VALKYRIE",
        "Sgt. Maya Vance",
        "ASSAULT / RECON",
        SoldierGender.FEMALE,
        R.drawable.img_operator_maya
    ),
    KANE(
        "WARDEN",
        "Capt. Marcus Kane",
        "TACTICAL LEAD",
        SoldierGender.MALE,
        R.drawable.img_operator_kane
    )
}

enum class WeaponId(
    val displayName: String,
    val category: String,
    val damage: Float,
    val headshotMult: Float,
    val fireRateRpm: Float,
    val magSize: Int,
    val reserveMax: Int,
    val reloadTimeSec: Float,
    val recoilPitch: Float,
    val recoilYaw: Float,
    val spreadHip: Float,
    val spreadAds: Float,
    val adsFov: Float,
    val autoFire: Boolean,
    val range: Float,
    val moveSpeedMult: Float,
    val statDmg: Float,
    val statRate: Float,
    val statCtrl: Float,
    val statRange: Float,
    val barrelLength: Float,
    val isSniper: Boolean = false
) {
    M4A1(
        "M4A1 SOPMOD", "ASSAULT RIFLE",
        damage = 28f, headshotMult = 2.15f, fireRateRpm = 720f,
        magSize = 30, reserveMax = 180, reloadTimeSec = 1.65f,
        recoilPitch = 1.35f, recoilYaw = 0.55f, spreadHip = 0.028f, spreadAds = 0.004f,
        adsFov = 50f, autoFire = true, range = 120f, moveSpeedMult = 0.96f,
        statDmg = 0.68f, statRate = 0.78f, statCtrl = 0.80f, statRange = 0.74f,
        barrelLength = 0.62f
    ),
    MP7A2(
        "MP7A2 CQB", "SMG",
        damage = 21f, headshotMult = 1.9f, fireRateRpm = 940f,
        magSize = 40, reserveMax = 240, reloadTimeSec = 1.35f,
        recoilPitch = 0.95f, recoilYaw = 0.68f, spreadHip = 0.022f, spreadAds = 0.007f,
        adsFov = 56f, autoFire = true, range = 75f, moveSpeedMult = 1.06f,
        statDmg = 0.48f, statRate = 0.95f, statCtrl = 0.88f, statRange = 0.46f,
        barrelLength = 0.48f
    ),
    M2010(
        "M2010 ESR", "SNIPER RIFLE",
        damage = 96f, headshotMult = 2.5f, fireRateRpm = 52f,
        magSize = 5, reserveMax = 35, reloadTimeSec = 2.15f,
        recoilPitch = 4.2f, recoilYaw = 0.9f, spreadHip = 0.065f, spreadAds = 0.0005f,
        adsFov = 22f, autoFire = false, range = 190f, moveSpeedMult = 0.86f,
        statDmg = 0.98f, statRate = 0.22f, statCtrl = 0.56f, statRange = 0.99f,
        barrelLength = 0.86f, isSniper = true
    ),
    M9A3(
        "M9A3 TAC", "SIDEARM",
        damage = 24f, headshotMult = 2.0f, fireRateRpm = 400f,
        magSize = 15, reserveMax = 90, reloadTimeSec = 1.15f,
        recoilPitch = 1.1f, recoilYaw = 0.4f, spreadHip = 0.032f, spreadAds = 0.008f,
        adsFov = 60f, autoFire = false, range = 55f, moveSpeedMult = 1.08f,
        statDmg = 0.52f, statRate = 0.58f, statCtrl = 0.90f, statRange = 0.35f,
        barrelLength = 0.36f
    )
}

enum class OpticAttachment(val label: String, val fovBonus: Float) {
    HOLO("EOTECH HOLO", 0f),
    RED_DOT("MICRO T2", 4f),
    SUPPRESSED("OPS SUPP", 2f)
}

data class GameSettings(
    val quality: GraphicsQuality = GraphicsQuality.HIGH,
    val shadowsEnabled: Boolean = true,
    val reflectionsEnabled: Boolean = true,
    val bloomEnabled: Boolean = true,
    val volumetricsEnabled: Boolean = true,
    val motionBlurEnabled: Boolean = true,
    val lock60Fps: Boolean = true,
    val sensitivity: Float = 1.0f,
    val audioVolume: Float = 0.85f,
    val baseFov: Float = 72f,
    val autoFireOnTarget: Boolean = false
)

data class PlayerLoadout(
    val operator: OperatorId = OperatorId.MAYA,
    val primaryWeapon: WeaponId = WeaponId.M4A1,
    val secondaryWeapon: WeaponId = WeaponId.M9A3,
    val attachment: OpticAttachment = OpticAttachment.HOLO
)

data class RadarBlip(
    val dx: Float,      // relative to player forward/right in normalized radar space [-1, 1]
    val dy: Float,
    val isEnemy: Boolean,
    val isObjective: Boolean = false,
    val isFemale: Boolean = false
)

data class KillFeedEntry(
    val id: Long,
    val killer: String,
    val victim: String,
    val weapon: String,
    val isHeadshot: Boolean,
    val isFriendlyKill: Boolean,
    val ageSec: Float = 0f
)

enum class MatchResult { ACTIVE, VICTORY, DEFEAT }

data class HudSnapshot(
    val matchResult: MatchResult = MatchResult.ACTIVE,
    val health: Float = 100f,
    val maxHealth: Float = 100f,
    val armor: Float = 50f,
    val maxArmor: Float = 50f,
    val ammoInMag: Int = 30,
    val magSize: Int = 30,
    val reserveAmmo: Int = 180,
    val weaponName: String = "M4A1 SOPMOD",
    val weaponId: WeaponId = WeaponId.M4A1,
    val grenades: Int = 3,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val isAds: Boolean = false,
    val isSniperScoped: Boolean = false,
    val isCrouching: Boolean = false,
    val isSprinting: Boolean = false,
    val leanAmount: Float = 0f,
    val spreadFactor: Float = 0.25f,
    val hitMarkerAlpha: Float = 0f,
    val hitMarkerKill: Boolean = false,
    val hitMarkerHeadshot: Boolean = false,
    val damageFlashAlpha: Float = 0f,
    val damageAngleRad: Float = 0f,
    val grenadeWarning: Boolean = false,
    val headingDeg: Float = 0f,
    val kills: Int = 0,
    val deaths: Int = 0,
    val headshots: Int = 0,
    val scoreAlly: Int = 0,
    val scoreEnemy: Int = 0,
    val targetScore: Int = 25,
    val wave: Int = 1,
    val aliveEnemies: Int = 0,
    val aliveAllies: Int = 0,
    val objectiveText: String = "SECURE COMMS RELAY",
    val objectiveProgress: Float = 0f,
    val canInteract: Boolean = false,
    val interactPrompt: String = "HOLD [SECURE]",
    val modeTitle: String = "CAMPAIGN OPS",
    val elapsedSec: Int = 0,
    val fps: Int = 60,
    val renderScalePct: Int = 92,
    val indoorEcho: Boolean = false,
    val radioCallout: String = "",
    val radioSpeaker: String = "",
    val isFemaleSpeaker: Boolean = false,
    val blips: List<RadarBlip> = emptyList(),
    val killFeed: List<KillFeedEntry> = emptyList(),
    val streakBanner: String = "",
    val streakAlpha: Float = 0f,
    val bestStreak: Int = 0,
    val accuracyPct: Int = 0,
    val targetLocked: Boolean = false
)
