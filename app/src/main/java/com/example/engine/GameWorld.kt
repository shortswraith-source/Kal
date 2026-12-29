package com.example.engine

import com.example.core.Aabb
import com.example.core.Vec3
import kotlin.math.cos
import kotlin.math.sin

enum class ShapeKind { BOX, CYLINDER, SPHERE, PLANE }

enum class PropKind { STATIC, DESTRUCTIBLE_CRATE, EXPLOSIVE_BARREL }

class WorldBlock(
    val id: Int,
    val shape: ShapeKind,
    val material: MaterialId,
    var x: Float,
    var y: Float,
    var z: Float,
    var sx: Float,
    var sy: Float,
    var sz: Float,
    var rotY: Float = 0f,
    var uvScaleX: Float = 1f,
    var uvScaleY: Float = 1f,
    var tintR: Float = 1f,
    var tintG: Float = 1f,
    var tintB: Float = 1f,
    var emissiveR: Float = 0f,
    var emissiveG: Float = 0f,
    var emissiveB: Float = 0f,
    val collides: Boolean = true,
    val castsShadow: Boolean = true,
    val propKind: PropKind = PropKind.STATIC,
    var hp: Float = 100f,
    var alive: Boolean = true
) {
    val aabb: Aabb = Aabb(
        x - sx * 0.5f, y - sy * 0.5f, z - sz * 0.5f,
        x + sx * 0.5f, y + sy * 0.5f, z + sz * 0.5f
    )
}

class PuddlePlane(
    val x: Float,
    val y: Float,
    val z: Float,
    val sx: Float,
    val sz: Float
)

class StaticLight(
    val x: Float,
    val y: Float,
    val z: Float,
    val range: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val intensity: Float,
    val flicker: Boolean = false
)

class GameWorld {
    val blocks = ArrayList<WorldBlock>(180)
    val puddles = ArrayList<PuddlePlane>(6)
    val staticLights = ArrayList<StaticLight>(8)
    val coverSpots = ArrayList<Vec3>(20)
    val enemySpawns = ArrayList<Vec3>(12)
    val allySpawns = ArrayList<Vec3>(6)
    val objectiveZones = ArrayList<Vec3>(4)
    val worldHalfSize = 44f
    val bunkerBox = Aabb(-8f, 0f, -26f, 8f, 4.4f, -14f)
    val apcX = 9.2f
    val apcZ = 3.0f
    var apcTurretYaw = 24f
    var objectiveBeaconX = 0f
    var objectiveBeaconZ = -20f
    var nextId = 1

    fun build() {
        blocks.clear()
        puddles.clear()
        staticLights.clear()
        coverSpots.clear()
        enemySpawns.clear()
        allySpawns.clear()
        objectiveZones.clear()
        nextId = 1

        // 1. Seamless terrain floor (outer desert sand + central wet military tarmac)
        addBox(0f, -0.25f, 0f, 150f, 0.5f, 150f, MaterialId.SAND, uvX = 24f, uvY = 24f, collides = false, castsShadow = false)
        addBox(0f, -0.02f, -2f, 54f, 0.04f, 60f, MaterialId.ASPHALT, uvX = 12f, uvY = 14f, collides = false, castsShadow = false)

        // 2. Planar Reflection Water/Rain Puddles in courtyard & flank lanes
        puddles.add(PuddlePlane(-1.5f, 0.03f, 2.5f, 13.5f, 9.5f))
        puddles.add(PuddlePlane(11.5f, 0.03f, -6.5f, 8.5f, 6.5f))
        puddles.add(PuddlePlane(-13.0f, 0.03f, -10.5f, 7.5f, 6.0f))

        // 3. Compound Perimeter Hesco/Concrete Walls
        buildPerimeterWalls()

        // 4. Distant Desert Canyon Mountain Ridge Silhouette
        buildCanyonBackdrop()

        // 5. Enterable Reinforced Command Bunker (North sector, z = -26..-14)
        buildCommandBunker()

        // 6. Elevated Tactical Watchtower (NE corner)
        buildWatchtower(19.5f, -16.5f)

        // 7. Ruined Urban Village Buildings (West & East flanks)
        buildRuinedHouse(-20f, -4f)
        buildRuinedHouse(20f, 7f)

        // 8. Armored 8x8 APC Vehicle (Courtyard right)
        buildArmoredApc(9.2f, 3.0f, -0.45f)

        // 9. Sandbag trenches, Jersey concrete barriers & tactical cover
        buildTacticalCover()

        // 10. Destructible Supply Crates & Explosive Fuel Barrels (chain reactions!)
        buildDestructibles()

        // 11. Floodlight Poles & Comms Relay Towers
        buildLightPoles()
        buildCommsRelay(0f, -20f)
        buildCommsRelay(-18f, -18f)
        buildCommsRelay(17f, -4f)

        // 12. Burning wreck flare near APC corner
        staticLights.add(StaticLight(14.5f, 1.3f, 13.5f, 16f, 1.0f, 0.45f, 0.12f, 5.2f, flicker = true))
        addCyl(14.5f, 0.45f, 13.5f, 0.9f, 0.9f, 0.9f, MaterialId.HAZARD_BARREL, emR = 1.4f, emG = 0.45f, emB = 0.08f)

        // 13. Tactical Cover Nodes, Spawns & Objectives
        coverSpots.addAll(listOf(
            Vec3(-7.5f, 0f, 9f), Vec3(6.5f, 0f, 10f), Vec3(-12f, 0f, 2f),
            Vec3(12f, 0f, -1f), Vec3(-14f, 0f, -9f), Vec3(14f, 0f, -10f),
            Vec3(-5f, 0f, -10f), Vec3(5f, 0f, -10f), Vec3(0f, 0f, -17f),
            Vec3(-18f, 0f, -3f), Vec3(18f, 0f, 7f), Vec3(-9f, 0f, -18f),
            Vec3(9f, 0f, -18f), Vec3(0f, 0f, 3f), Vec3(-15f, 0f, 12f),
            Vec3(15f, 0f, 12f)
        ))

        allySpawns.addAll(listOf(
            Vec3(-2.5f, 0f, 19.5f),
            Vec3(2.8f, 0f, 20.5f),
            Vec3(0f, 0f, 23.0f),
            Vec3(-5.5f, 0f, 21.0f)
        ))

        enemySpawns.addAll(listOf(
            Vec3(0f, 0f, -29f),
            Vec3(-14f, 0f, -24f),
            Vec3(14f, 0f, -24f),
            Vec3(-23f, 0f, -8f),
            Vec3(23f, 0f, -9f),
            Vec3(-18f, 0f, 4f),
            Vec3(19f, 0f, 3f),
            Vec3(0f, 0f, -19f)
        ))

        objectiveZones.addAll(listOf(
            Vec3(0f, 0f, -20f),
            Vec3(-18f, 0f, -18f),
            Vec3(17f, 0f, -4f)
        ))
    }

    fun isInsideBunker(x: Float, y: Float, z: Float): Boolean {
        return x > bunkerBox.minX && x < bunkerBox.maxX &&
            y > bunkerBox.minY && y < bunkerBox.maxY &&
            z > bunkerBox.minZ && z < bunkerBox.maxZ
    }

    fun resetDestructibles() {
        for (b in blocks) {
            if (b.propKind != PropKind.STATIC) {
                b.alive = true
                b.hp = if (b.propKind == PropKind.EXPLOSIVE_BARREL) 38f else 62f
            }
        }
    }

    private fun buildPerimeterWalls() {
        // North wall
        addBox(0f, 2.2f, -35f, 70f, 4.4f, 1.4f, MaterialId.CONCRETE, uvX = 16f, uvY = 2f)
        // South wall behind player
        addBox(0f, 2.2f, 31f, 70f, 4.4f, 1.4f, MaterialId.CONCRETE, uvX = 16f, uvY = 2f)
        // West wall
        addBox(-34f, 2.2f, -2f, 1.4f, 4.4f, 67f, MaterialId.CONCRETE, uvX = 16f, uvY = 2f)
        // East wall
        addBox(34f, 2.2f, -2f, 1.4f, 4.4f, 67f, MaterialId.CONCRETE, uvX = 16f, uvY = 2f)
        // Concrete buttress pillars along perimeter
        for (i in -3..3) {
            addBox(i * 10f, 2.7f, -34.2f, 1.8f, 5.4f, 1.8f, MaterialId.CONCRETE, uvX = 1f, uvY = 2f)
        }
    }

    private fun buildCanyonBackdrop() {
        val count = 14
        for (i in 0 until count) {
            val ang = (i.toFloat() / count) * (Math.PI * 2.0).toFloat()
            val dist = 62f + (i % 3) * 10f
            val h = 16f + (i % 4) * 7f
            val w = 22f + (i % 3) * 6f
            addBox(
                cos(ang) * dist, h * 0.42f, sin(ang) * dist,
                w, h, 18f,
                MaterialId.SAND, uvX = 4f, uvY = 3f,
                tintR = 0.85f, tintG = 0.78f, tintB = 0.68f,
                collides = false, castsShadow = false
            )
        }
    }

    private fun buildCommandBunker() {
        // Back wall
        addBox(0f, 2.1f, -26f, 16.4f, 4.2f, 0.9f, MaterialId.CONCRETE, uvX = 4f, uvY = 1.5f)
        // Left & Right side walls with wide side doorways
        addBox(-8f, 2.1f, -23.2f, 0.9f, 4.2f, 5.6f, MaterialId.CONCRETE, uvX = 2f, uvY = 1.5f)
        addBox(-8f, 2.1f, -15.6f, 0.9f, 4.2f, 3.2f, MaterialId.CONCRETE, uvX = 1.2f, uvY = 1.5f)
        addBox(8f, 2.1f, -23.2f, 0.9f, 4.2f, 5.6f, MaterialId.CONCRETE, uvX = 2f, uvY = 1.5f)
        addBox(8f, 2.1f, -15.6f, 0.9f, 4.2f, 3.2f, MaterialId.CONCRETE, uvX = 1.2f, uvY = 1.5f)
        // Front wall split by wide center entry (gap x = -2.8 .. 2.8)
        addBox(-5.4f, 2.1f, -14f, 5.2f, 4.2f, 0.9f, MaterialId.CONCRETE, uvX = 2f, uvY = 1.5f)
        addBox(5.4f, 2.1f, -14f, 5.2f, 4.2f, 0.9f, MaterialId.CONCRETE, uvX = 2f, uvY = 1.5f)
        // Header beam above front doorway
        addBox(0f, 3.65f, -14f, 5.8f, 1.1f, 0.95f, MaterialId.CONCRETE, uvX = 2f, uvY = 0.6f)
        // Heavy reinforced roof slab + parapet
        addBox(0f, 4.4f, -20f, 17.6f, 0.65f, 13.4f, MaterialId.CONCRETE, uvX = 5f, uvY = 4f)
        addBox(0f, 5.0f, -13.7f, 17.6f, 0.6f, 0.55f, MaterialId.METAL_ARMOR, uvX = 6f, uvY = 0.5f)
        // Interior tactical console desk
        addBox(-4.2f, 0.55f, -22.5f, 3.6f, 1.1f, 1.3f, MaterialId.METAL_ARMOR, uvX = 1.5f, uvY = 0.8f)
        addBox(-4.2f, 1.35f, -22.6f, 1.6f, 0.55f, 0.12f, MaterialId.OPTIC_GLASS, emR = 0.1f, emG = 0.85f, emB = 1.1f)
        // Overhead glowing amber bunker lights
        addBox(-3.5f, 3.92f, -20f, 1.4f, 0.12f, 0.35f, MaterialId.METAL_ARMOR, emR = 2.1f, emG = 1.35f, emB = 0.55f, collides = false, castsShadow = false)
        addBox(3.5f, 3.92f, -20f, 1.4f, 0.12f, 0.35f, MaterialId.METAL_ARMOR, emR = 2.1f, emG = 1.35f, emB = 0.55f, collides = false, castsShadow = false)
        staticLights.add(StaticLight(-3.5f, 3.6f, -20f, 15f, 1.0f, 0.72f, 0.36f, 4.6f))
        staticLights.add(StaticLight(3.5f, 3.6f, -20f, 15f, 1.0f, 0.72f, 0.36f, 4.6f))
    }

    private fun buildWatchtower(tx: Float, tz: Float) {
        val h = 6.2f
        val off = 1.8f
        // Four steel legs
        addBox(tx - off, h * 0.5f, tz - off, 0.35f, h, 0.35f, MaterialId.METAL_ARMOR)
        addBox(tx + off, h * 0.5f, tz - off, 0.35f, h, 0.35f, MaterialId.METAL_ARMOR)
        addBox(tx - off, h * 0.5f, tz + off, 0.35f, h, 0.35f, MaterialId.METAL_ARMOR)
        addBox(tx + off, h * 0.5f, tz + off, 0.35f, h, 0.35f, MaterialId.METAL_ARMOR)
        // Elevated platform
        addBox(tx, h, tz, 4.4f, 0.35f, 4.4f, MaterialId.WOOD_CRATE, uvX = 2f, uvY = 2f)
        // Sandbag parapet
        addBox(tx, h + 0.65f, tz + 1.95f, 4.1f, 0.95f, 0.45f, MaterialId.SANDBAG, uvX = 2.5f, uvY = 0.8f)
        addBox(tx - 1.95f, h + 0.65f, tz, 0.45f, 0.95f, 4.1f, MaterialId.SANDBAG, uvX = 2.5f, uvY = 0.8f)
        addBox(tx + 1.95f, h + 0.65f, tz, 0.45f, 0.95f, 4.1f, MaterialId.SANDBAG, uvX = 2.5f, uvY = 0.8f)
        // Canopy roof & red beacon light
        addBox(tx - off, h + 1.7f, tz - off, 0.2f, 2.8f, 0.2f, MaterialId.METAL_ARMOR)
        addBox(tx + off, h + 1.7f, tz - off, 0.2f, 2.8f, 0.2f, MaterialId.METAL_ARMOR)
        addBox(tx - off, h + 1.7f, tz + off, 0.2f, 2.8f, 0.2f, MaterialId.METAL_ARMOR)
        addBox(tx + off, h + 1.7f, tz + off, 0.2f, 2.8f, 0.2f, MaterialId.METAL_ARMOR)
        addBox(tx, h + 3.15f, tz, 4.8f, 0.25f, 4.8f, MaterialId.METAL_ARMOR, uvX = 2f, uvY = 2f)
        addSphere(tx, h + 3.55f, tz, 0.35f, MaterialId.OPTIC_GLASS, emR = 2.4f, emG = 0.35f, emB = 0.15f, collides = false)
        staticLights.add(StaticLight(tx, h + 3.4f, tz, 18f, 1.0f, 0.25f, 0.12f, 4.2f, flicker = true))
    }

    private fun buildRuinedHouse(hx: Float, hz: Float) {
        addBox(hx, 2.0f, hz - 3.6f, 7.6f, 4.0f, 0.65f, MaterialId.BRICK, uvX = 3f, uvY = 2f)
        addBox(hx - 3.6f, 1.7f, hz, 0.65f, 3.4f, 7.2f, MaterialId.BRICK, uvX = 3f, uvY = 1.6f)
        addBox(hx + 3.6f, 1.3f, hz + 1.5f, 0.65f, 2.6f, 4.2f, MaterialId.BRICK, uvX = 2f, uvY = 1.2f)
        addBox(hx - 1.8f, 1.4f, hz + 3.6f, 3.8f, 2.8f, 0.65f, MaterialId.BRICK, uvX = 2f, uvY = 1.4f)
        addBox(hx + 2.6f, 0.9f, hz + 3.6f, 2.2f, 1.8f, 0.65f, MaterialId.BRICK, uvX = 1.5f, uvY = 1.0f)
        // Partial concrete roof overhang
        addBox(hx - 1.4f, 3.9f, hz - 1.6f, 4.8f, 0.35f, 4.2f, MaterialId.CONCRETE, uvX = 2f, uvY = 2f)
    }

    private fun buildArmoredApc(ax: Float, az: Float, yawRad: Float) {
        // Armored hull body
        addBox(ax, 1.25f, az, 3.2f, 1.3f, 6.2f, MaterialId.METAL_ARMOR, uvX = 2f, uvY = 1f, tintR = 0.85f, tintG = 0.84f, tintB = 0.72f)
        // Upper sloped superstructure (turret + autocannon rendered dynamically with rotation in FpsRenderer!)
        addBox(ax, 2.1f, az - 0.3f, 2.5f, 0.65f, 4.2f, MaterialId.METAL_ARMOR, uvX = 1.5f, uvY = 0.8f, tintR = 0.82f, tintG = 0.80f, tintB = 0.68f)
        // Heavy 8x8 Armored Wheels
        for (side in listOf(-1.65f, 1.65f)) {
            for (zOff in listOf(-2.2f, -0.75f, 0.75f, 2.2f)) {
                addBox(ax + side, 0.62f, az + zOff, 0.55f, 1.24f, 1.15f, MaterialId.GUNMETAL, tintR = 0.45f, tintG = 0.45f, tintB = 0.45f, collides = false)
            }
        }
        // Emissive Headlights
        addBox(ax - 1.1f, 1.45f, az + 3.12f, 0.35f, 0.18f, 0.08f, MaterialId.OPTIC_GLASS, emR = 2.0f, emG = 1.8f, emB = 1.2f, collides = false)
        addBox(ax + 1.1f, 1.45f, az + 3.12f, 0.35f, 0.18f, 0.08f, MaterialId.OPTIC_GLASS, emR = 2.0f, emG = 1.8f, emB = 1.2f, collides = false)
        staticLights.add(StaticLight(ax, 1.6f, az + 4.2f, 14f, 1.0f, 0.88f, 0.65f, 3.4f))
    }

    private fun buildTacticalCover() {
        // Spawn sandbag line
        addBox(-3.5f, 0.55f, 13.5f, 4.4f, 1.1f, 0.85f, MaterialId.SANDBAG, uvX = 3f, uvY = 1f)
        addBox(3.5f, 0.55f, 13.5f, 4.0f, 1.1f, 0.85f, MaterialId.SANDBAG, uvX = 3f, uvY = 1f)
        // Courtyard concrete Jersey barriers
        addBox(-7.8f, 0.62f, 7.2f, 3.8f, 1.24f, 0.72f, MaterialId.CONCRETE, uvX = 2f, uvY = 1f)
        addBox(5.2f, 0.62f, -4.5f, 3.6f, 1.24f, 0.72f, MaterialId.CONCRETE, uvX = 2f, uvY = 1f)
        addBox(-5.6f, 0.62f, -7.8f, 3.4f, 1.24f, 0.72f, MaterialId.CONCRETE, uvX = 2f, uvY = 1f)
        addBox(-11.5f, 0.62f, -1.5f, 0.72f, 1.24f, 4.2f, MaterialId.CONCRETE, uvX = 2f, uvY = 1f)
        addBox(12.2f, 0.62f, -11.5f, 4.0f, 1.24f, 0.72f, MaterialId.CONCRETE, uvX = 2f, uvY = 1f)
        // Central sandbag bunker low wall
        addBox(0f, 0.52f, -1.8f, 3.6f, 1.04f, 0.85f, MaterialId.SANDBAG, uvX = 2.5f, uvY = 1f)
        // Flank heavy concrete blocks
        addBox(-13f, 1.1f, -15f, 2.6f, 2.2f, 2.6f, MaterialId.CONCRETE, uvX = 1.5f, uvY = 1.2f)
        addBox(12f, 1.1f, 12f, 3.0f, 2.2f, 1.4f, MaterialId.CONCRETE, uvX = 2f, uvY = 1.2f)
    }

    private fun buildDestructibles() {
        // Destructible timber supply crates
        addCrate(-6.2f, 0.65f, 2.0f, 1.3f)
        addCrate(-6.2f, 1.95f, 2.0f, 1.15f)
        addCrate(3.4f, 0.65f, 7.6f, 1.3f)
        addCrate(10.5f, 0.65f, -7.2f, 1.3f)
        addCrate(-9.5f, 0.65f, -8.5f, 1.25f)
        addCrate(0f, 0.65f, -9.8f, 1.35f)
        addCrate(14.5f, 0.65f, -2.2f, 1.25f)
        addCrate(-15.5f, 0.65f, 6.2f, 1.3f)

        // Explosive Red Fuel Barrels (shoot to trigger chain-reaction blast!)
        addBarrel(-3.5f, 0.62f, -3.5f)
        addBarrel(-2.5f, 0.62f, -3.1f)
        addBarrel(6.4f, 0.62f, -1.8f)
        addBarrel(-10.8f, 0.62f, -12.0f)
        addBarrel(13.5f, 0.62f, -15.5f)
        addBarrel(5.5f, 0.62f, 8.8f)
        addBarrel(-15.5f, 0.62f, -5.0f)
        addBarrel(0f, 0.62f, -15.2f)
    }

    private fun buildLightPoles() {
        val poles = listOf(Pair(-12f, 12f), Pair(12f, -18f), Pair(-16f, -12f))
        for ((px, pz) in poles) {
            addCyl(px, 3.8f, pz, 0.22f, 7.6f, 0.22f, MaterialId.GUNMETAL)
            addBox(px, 7.75f, pz, 1.2f, 0.22f, 0.65f, MaterialId.METAL_ARMOR, emR = 2.0f, emG = 1.9f, emB = 1.6f, collides = false)
            staticLights.add(StaticLight(px, 7.3f, pz, 22f, 0.96f, 0.92f, 0.80f, 3.2f))
        }
    }

    private fun buildCommsRelay(rx: Float, rz: Float) {
        addBox(rx, 0.65f, rz, 1.4f, 1.3f, 1.4f, MaterialId.METAL_ARMOR, uvX = 1f, uvY = 1f)
        addCyl(rx, 2.3f, rz, 0.24f, 2.4f, 0.24f, MaterialId.GUNMETAL)
        addSphere(rx, 3.65f, rz, 0.36f, MaterialId.OPTIC_GLASS, emR = 0.2f, emG = 1.9f, emB = 2.6f, collides = false)
    }

    private fun addBox(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        mat: MaterialId,
        uvX: Float = 1f, uvY: Float = 1f,
        tintR: Float = 1f, tintG: Float = 1f, tintB: Float = 1f,
        emR: Float = 0f, emG: Float = 0f, emB: Float = 0f,
        collides: Boolean = true, castsShadow: Boolean = true
    ) {
        blocks.add(
            WorldBlock(
                id = nextId++, shape = ShapeKind.BOX, material = mat,
                x = x, y = y, z = z, sx = sx, sy = sy, sz = sz,
                uvScaleX = uvX, uvScaleY = uvY,
                tintR = tintR, tintG = tintG, tintB = tintB,
                emissiveR = emR, emissiveG = emG, emissiveB = emB,
                collides = collides, castsShadow = castsShadow
            )
        )
    }

    private fun addCyl(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        mat: MaterialId,
        emR: Float = 0f, emG: Float = 0f, emB: Float = 0f
    ) {
        blocks.add(
            WorldBlock(
                id = nextId++, shape = ShapeKind.CYLINDER, material = mat,
                x = x, y = y, z = z, sx = sx, sy = sy, sz = sz,
                emissiveR = emR, emissiveG = emG, emissiveB = emB
            )
        )
    }

    private fun addSphere(
        x: Float, y: Float, z: Float, diameter: Float,
        mat: MaterialId,
        emR: Float = 0f, emG: Float = 0f, emB: Float = 0f,
        collides: Boolean = true
    ) {
        blocks.add(
            WorldBlock(
                id = nextId++, shape = ShapeKind.SPHERE, material = mat,
                x = x, y = y, z = z, sx = diameter, sy = diameter, sz = diameter,
                emissiveR = emR, emissiveG = emG, emissiveB = emB,
                collides = collides, castsShadow = false
            )
        )
    }

    private fun addCrate(x: Float, y: Float, z: Float, size: Float) {
        blocks.add(
            WorldBlock(
                id = nextId++, shape = ShapeKind.BOX, material = MaterialId.WOOD_CRATE,
                x = x, y = y, z = z, sx = size, sy = size, sz = size,
                propKind = PropKind.DESTRUCTIBLE_CRATE, hp = 62f
            )
        )
    }

    private fun addBarrel(x: Float, y: Float, z: Float) {
        blocks.add(
            WorldBlock(
                id = nextId++, shape = ShapeKind.CYLINDER, material = MaterialId.HAZARD_BARREL,
                x = x, y = y, z = z, sx = 0.85f, sy = 1.24f, sz = 0.85f,
                propKind = PropKind.EXPLOSIVE_BARREL, hp = 38f
            )
        )
    }
}
