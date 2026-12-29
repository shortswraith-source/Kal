package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.AppScreen
import com.example.core.Difficulty
import com.example.core.GameMode
import com.example.core.GameSettings
import com.example.core.GraphicsQuality
import com.example.core.OpticAttachment
import com.example.core.OperatorId
import com.example.core.PlayerLoadout
import com.example.core.SoldierGender
import com.example.core.WeaponId
import com.example.core.WeatherPreset
import com.example.ui.theme.AmberGold
import com.example.ui.theme.FriendlyEmerald
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TacticalBlack
import com.example.ui.theme.TacticalBorder
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalObsidian
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MainMenuScreen(
    loadout: PlayerLoadout,
    settings: GameSettings,
    bestKills: Int,
    bestWave: Int,
    onQuickDeploy: () -> Unit,
    onNavigate: (AppScreen) -> Unit
) {
    val previewHero = if (LocalInspectionMode.current) painterResource(R.drawable.img_menu_hero) else null
    val previewOp = if (LocalInspectionMode.current) painterResource(loadout.operator.portraitRes) else null

    Box(modifier = Modifier.fillMaxSize().background(TacticalBlack)) {
        AsyncImage(
            model = R.drawable.img_menu_hero,
            contentDescription = "IRON VEIL Tactical Key Art",
            placeholder = previewHero,
            error = previewHero,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // Atmospheric gradient scrim so typography pops effortlessly
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0.0f to TacticalBlack.copy(alpha = 0.94f),
                    0.42f to TacticalBlack.copy(alpha = 0.72f),
                    0.78f to TacticalBlack.copy(alpha = 0.25f),
                    1.0f to TacticalBlack.copy(alpha = 0.65f)
                )
            )
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.0f to TacticalBlack.copy(alpha = 0.65f),
                    0.35f to Color.Transparent,
                    1.0f to TacticalBlack.copy(alpha = 0.85f)
                )
            )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Command Column
            Column(
                modifier = Modifier.weight(1.1f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header Wordmark
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(width = 4.dp, height = 16.dp).background(AmberGold))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TASK FORCE // BLACK SECTOR",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberGold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "IRON VEIL",
                        style = MaterialTheme.typography.displayLarge.copy(fontSize = 52.sp, letterSpacing = 6.sp),
                        color = TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TechBadge(text = if (settings.lock60Fps) "60 FPS LOCK" else "UNCAPPED", accent = FriendlyEmerald)
                        TechBadge(text = "PBR + SHADOWS", accent = TacticalCyan)
                        TechBadge(text = settings.quality.title, accent = AmberGold)
                    }
                }

                // Primary Tactical Navigation Stack
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.width(268.dp)
                ) {
                    Button(
                        onClick = onQuickDeploy,
                        shape = CutCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = TacticalBlack),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("menu_deploy_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "QUICK DEPLOY",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    MenuCommandTile(
                        title = "OPERATIONS",
                        subtitle = "CAMPAIGN • TDM • S&D • SURVIVAL",
                        icon = Icons.Default.MilitaryTech,
                        tag = "menu_operations_button",
                        onClick = { onNavigate(AppScreen.DEPLOY) }
                    )
                    MenuCommandTile(
                        title = "ARMORY",
                        subtitle = "${loadout.operator.callsign} • ${loadout.primaryWeapon.displayName}",
                        icon = Icons.Default.Shield,
                        tag = "menu_armory_button",
                        onClick = { onNavigate(AppScreen.ARMORY) }
                    )
                    MenuCommandTile(
                        title = "GRAPHICS",
                        subtitle = "REFLECT • BLOOM • VOLUMETRICS",
                        icon = Icons.Default.Tune,
                        tag = "menu_settings_button",
                        onClick = { onNavigate(AppScreen.SETTINGS) }
                    )
                }

                // Bottom Record Strip
                Text(
                    text = "BEST KILLS: $bestKills   •   MAX WAVE: $bestWave   •   OFFLINE READY",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            // Right Operator Telemetry Card
            Column(
                modifier = Modifier.weight(0.62f),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Bottom
            ) {
                Surface(
                    shape = CutCornerShape(10.dp),
                    color = TacticalObsidian.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, TacticalBorder),
                    modifier = Modifier
                        .width(230.dp)
                        .clickable { onNavigate(AppScreen.ARMORY) }
                        .testTag("menu_operator_card")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AsyncImage(
                            model = loadout.operator.portraitRes,
                            contentDescription = loadout.operator.fullName,
                            placeholder = previewOp,
                            error = previewOp,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CutCornerShape(6.dp))
                                .border(1.dp, AmberGold.copy(alpha = 0.7f), CutCornerShape(6.dp))
                        )
                        Column {
                            Text(
                                text = loadout.operator.callsign,
                                style = MaterialTheme.typography.titleMedium,
                                color = AmberGold
                            )
                            Text(
                                text = loadout.operator.fullName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = if (loadout.operator.gender == SoldierGender.FEMALE) "FEMALE SPEC-OPS" else "MALE SPEC-OPS",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
                                color = TacticalCyan
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeployScreen(
    mode: GameMode,
    weather: WeatherPreset,
    difficulty: Difficulty,
    onSelectMode: (GameMode) -> Unit,
    onSelectWeather: (WeatherPreset) -> Unit,
    onSelectDifficulty: (Difficulty) -> Unit,
    onLaunch: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val previewMap = if (LocalInspectionMode.current) painterResource(R.drawable.img_map_outpost) else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        SubScreenHeader(title = "OPERATIONS BRIEFING", onBack = onBack)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Left: Map Preview & Mission Mode selector
            Column(modifier = Modifier.weight(1.1f).verticalScroll(rememberScrollState())) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 7.5f)
                        .clip(CutCornerShape(8.dp))
                        .border(1.dp, TacticalBorder, CutCornerShape(8.dp))
                ) {
                    AsyncImage(
                        model = R.drawable.img_map_outpost,
                        contentDescription = "Forward Operating Base Outpost 07",
                        placeholder = previewMap,
                        error = previewMap,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.verticalGradient(0f to Color.Transparent, 1f to TacticalBlack.copy(alpha = 0.85f))
                        )
                    )
                    Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                        Text("SECTOR 07 // IRON OUTPOST", style = MaterialTheme.typography.titleMedium, color = AmberGold)
                        Text(
                            "Enterable Bunker • Planar Reflections • Armored APC • Destructibles",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("SELECT MODE", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    GameMode.entries.forEach { m ->
                        val active = m == mode
                        Surface(
                            shape = CutCornerShape(6.dp),
                            color = if (active) AmberGold.copy(alpha = 0.18f) else TacticalSlate,
                            border = BorderStroke(1.dp, if (active) AmberGold else TacticalBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clickable { onSelectMode(m) }
                                .testTag("mode_${m.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(6.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(m.shortCode, style = MaterialTheme.typography.titleMedium, color = if (active) AmberGold else TextPrimary)
                                Text(m.title.split(" ").first(), style = MaterialTheme.typography.labelMedium.copy(fontSize = 8.sp), color = TextSecondary)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(mode.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }

            // Right: Weather, Time-of-Day, Difficulty & Launch
            Column(
                modifier = Modifier.weight(0.9f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ENVIRONMENT & WEATHER", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeatherPreset.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { w ->
                                    val active = w == weather
                                    Surface(
                                        shape = CutCornerShape(6.dp),
                                        color = if (active) TacticalCyan.copy(alpha = 0.18f) else TacticalSlate,
                                        border = BorderStroke(1.dp, if (active) TacticalCyan else TacticalBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clickable { onSelectWeather(w) }
                                            .testTag("weather_${w.name.lowercase()}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(w.title, style = MaterialTheme.typography.labelLarge, color = if (active) TacticalCyan else TextPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text("AI DIFFICULTY", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Difficulty.entries.forEach { d ->
                            val active = d == difficulty
                            Surface(
                                shape = CutCornerShape(6.dp),
                                color = if (active) AmberGold.copy(alpha = 0.18f) else TacticalSlate,
                                border = BorderStroke(1.dp, if (active) AmberGold else TacticalBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clickable { onSelectDifficulty(d) }
                                    .testTag("diff_${d.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(d.title, style = MaterialTheme.typography.labelLarge, color = if (active) AmberGold else TextPrimary)
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onLaunch,
                    shape = CutCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = TacticalBlack),
                    modifier = Modifier.fillMaxWidth().height(54.dp).testTag("launch_mission_button")
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("LAUNCH MISSION", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
fun ArmoryScreen(
    loadout: PlayerLoadout,
    onSelectOperator: (OperatorId) -> Unit,
    onSelectWeapon: (WeaponId) -> Unit,
    onSelectAttachment: (OpticAttachment) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val primaries = listOf(WeaponId.M4A1, WeaponId.MP7A2, WeaponId.M2010)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        SubScreenHeader(title = "ARMORY & OPERATORS", onBack = onBack)
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Left: Male & Female Operator Selection
            Column(modifier = Modifier.weight(0.85f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SELECT OPERATOR (MALE & FEMALE)", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                OperatorId.entries.forEach { op ->
                    val active = op == loadout.operator
                    val prev = if (LocalInspectionMode.current) painterResource(op.portraitRes) else null
                    Surface(
                        shape = CutCornerShape(8.dp),
                        color = if (active) AmberGold.copy(alpha = 0.14f) else TacticalSlate,
                        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) AmberGold else TacticalBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clickable { onSelectOperator(op) }
                            .testTag("operator_${op.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = op.portraitRes,
                                contentDescription = op.fullName,
                                placeholder = prev,
                                error = prev,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(82.dp).clip(CutCornerShape(6.dp))
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(op.callsign, style = MaterialTheme.typography.headlineMedium, color = if (active) AmberGold else TextPrimary)
                                Text(op.fullName, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(op.role, style = MaterialTheme.typography.labelMedium, color = TacticalCyan)
                            }
                        }
                    }
                }
            }

            // Right: Weapons & Attachments
            Column(
                modifier = Modifier.weight(1.15f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("PRIMARY FIREARM", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    primaries.forEach { wp ->
                        val active = wp == loadout.primaryWeapon
                        Surface(
                            shape = CutCornerShape(6.dp),
                            color = if (active) AmberGold.copy(alpha = 0.18f) else TacticalSlate,
                            border = BorderStroke(1.dp, if (active) AmberGold else TacticalBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clickable { onSelectWeapon(wp) }
                                .testTag("weapon_${wp.name.lowercase()}")
                        ) {
                            Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(wp.displayName.split(" ").first(), style = MaterialTheme.typography.titleMedium, color = if (active) AmberGold else TextPrimary)
                                Text(wp.category.split(" ").first(), style = MaterialTheme.typography.labelMedium.copy(fontSize = 8.sp), color = TextSecondary)
                            }
                        }
                    }
                }

                // Weapon Ballistics Stat Card
                val cur = loadout.primaryWeapon
                Surface(
                    shape = CutCornerShape(8.dp),
                    color = TacticalObsidian,
                    border = BorderStroke(1.dp, TacticalBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(cur.displayName, style = MaterialTheme.typography.headlineMedium, color = AmberGold)
                            Text("${cur.magSize} / ${cur.reserveMax}", style = MaterialTheme.typography.labelLarge, color = TacticalCyan)
                        }
                        StatBar("DAMAGE", cur.statDmg)
                        StatBar("FIRE RATE", cur.statRate)
                        StatBar("CONTROL", cur.statCtrl)
                        StatBar("RANGE", cur.statRange)
                    }
                }

                Text("OPTIC & MUZZLE", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OpticAttachment.entries.forEach { att ->
                        val active = att == loadout.attachment
                        Surface(
                            shape = CutCornerShape(6.dp),
                            color = if (active) TacticalCyan.copy(alpha = 0.18f) else TacticalSlate,
                            border = BorderStroke(1.dp, if (active) TacticalCyan else TacticalBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable { onSelectAttachment(att) }
                                .testTag("att_${att.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(att.label, style = MaterialTheme.typography.labelMedium, color = if (active) TacticalCyan else TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    settings: GameSettings,
    onApplyPreset: (GraphicsQuality) -> Unit,
    onUpdate: (GameSettings) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        SubScreenHeader(title = "GRAPHICS & ENGINE", onBack = onBack)
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("RENDER QUALITY PRESET", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    GraphicsQuality.entries.forEach { q ->
                        val active = q == settings.quality
                        Surface(
                            shape = CutCornerShape(6.dp),
                            color = if (active) AmberGold.copy(alpha = 0.18f) else TacticalSlate,
                            border = BorderStroke(1.dp, if (active) AmberGold else TacticalBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable { onApplyPreset(q) }
                                .testTag("quality_${q.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(q.title, style = MaterialTheme.typography.labelLarge, color = if (active) AmberGold else TextPrimary)
                            }
                        }
                    }
                }
                ToggleRow("60 FPS FRAME LOCK", settings.lock60Fps) { onUpdate(settings.copy(lock60Fps = it)) }
                ToggleRow("REAL-TIME SHADOWS (PCF)", settings.shadowsEnabled) { onUpdate(settings.copy(shadowsEnabled = it)) }
                ToggleRow("PLANAR REFLECTIONS", settings.reflectionsEnabled) { onUpdate(settings.copy(reflectionsEnabled = it)) }
                ToggleRow("EMISSIVE BLOOM", settings.bloomEnabled) { onUpdate(settings.copy(bloomEnabled = it)) }
                ToggleRow("VOLUMETRIC FOG & RAYS", settings.volumetricsEnabled) { onUpdate(settings.copy(volumetricsEnabled = it)) }
                ToggleRow("RADIAL MOTION BLUR", settings.motionBlurEnabled) { onUpdate(settings.copy(motionBlurEnabled = it)) }
            }

            Column(
                modifier = Modifier.weight(0.95f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("CONTROLS & AUDIO", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                ToggleRow("AUTO-FIRE ON TARGET", settings.autoFireOnTarget) {
                    onUpdate(settings.copy(autoFireOnTarget = it))
                }
                SliderSetting("AIM SENSITIVITY", "${"%.2f".format(settings.sensitivity)}x", settings.sensitivity, 0.4f..2.2f) {
                    onUpdate(settings.copy(sensitivity = it))
                }
                SliderSetting("BASE FOV", "${settings.baseFov.toInt()}°", settings.baseFov, 60f..92f) {
                    onUpdate(settings.copy(baseFov = it))
                }
                SliderSetting("SPATIAL AUDIO", "${(settings.audioVolume * 100).toInt()}%", settings.audioVolume, 0f..1f) {
                    onUpdate(settings.copy(audioVolume = it))
                }
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = CutCornerShape(8.dp),
                    color = TacticalObsidian,
                    border = BorderStroke(1.dp, TacticalBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("KEYBOARD / GAMEPAD SUPPORT", style = MaterialTheme.typography.labelMedium, color = TacticalCyan)
                        Text("WASD Move • Mouse/Arrows Look • Shift Sprint • Space Jump • C Crouch • Q/E Lean • R Reload • G Frag • 1/2 Swap • V Inspect", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = AmberGold)
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
        Spacer(modifier = Modifier.weight(1f))
        Box(modifier = Modifier.width(64.dp).height(2.dp).background(AmberGold))
    }
}

@Composable
private fun MenuCommandTile(title: String, subtitle: String, icon: ImageVector, tag: String, onClick: () -> Unit) {
    Surface(
        shape = CutCornerShape(6.dp),
        color = TacticalObsidian.copy(alpha = 0.76f),
        border = BorderStroke(1.dp, TacticalBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = AmberGold, modifier = Modifier.size(20.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp), color = TextMuted)
            }
        }
    }
}

@Composable
private fun TechBadge(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .background(TacticalObsidian.copy(alpha = 0.75f), CutCornerShape(4.dp))
            .border(1.dp, accent.copy(alpha = 0.65f), CutCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp), color = accent)
    }
}

@Composable
private fun StatBar(label: String, value: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = Modifier.width(76.dp))
        LinearProgressIndicator(
            progress = { value.coerceIn(0f, 1f) },
            color = AmberGold,
            trackColor = TacticalSlate,
            modifier = Modifier.weight(1f).height(6.dp).clip(CutCornerShape(3.dp))
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Surface(
        shape = CutCornerShape(6.dp),
        color = TacticalObsidian,
        border = BorderStroke(1.dp, TacticalBorder),
        modifier = Modifier.fillMaxWidth().height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                colors = SwitchDefaults.colors(checkedThumbColor = TacticalBlack, checkedTrackColor = AmberGold)
            )
        }
    }
}

@Composable
private fun SliderSetting(label: String, readout: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Surface(
        shape = CutCornerShape(6.dp),
        color = TacticalObsidian,
        border = BorderStroke(1.dp, TacticalBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                Text(readout, fontFamily = JetBrainsMono, fontSize = 11.sp, color = AmberGold)
            }
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = range,
                colors = SliderDefaults.colors(thumbColor = AmberGold, activeTrackColor = AmberGold, inactiveTrackColor = TacticalSlate)
            )
        }
    }
}
