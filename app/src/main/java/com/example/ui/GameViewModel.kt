package com.example.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SpatialAudioEngine
import com.example.core.AppScreen
import com.example.core.Difficulty
import com.example.core.GameMode
import com.example.core.GameSettings
import com.example.core.GraphicsQuality
import com.example.core.HudSnapshot
import com.example.core.MatchResult
import com.example.core.OpticAttachment
import com.example.core.OperatorId
import com.example.core.PlayerLoadout
import com.example.core.PreferencesStore
import com.example.core.WeaponId
import com.example.core.WeatherPreset
import com.example.engine.GameSimulation
import com.example.engine.GameWorld
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = PreferencesStore(app)
    val world = GameWorld().also { it.build() }
    val audio = SpatialAudioEngine()
    val sim = GameSimulation(world, audio)

    private val _screen = MutableStateFlow(AppScreen.MENU)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _settings = MutableStateFlow(GameSettings())
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    private val _loadout = MutableStateFlow(PlayerLoadout())
    val loadout: StateFlow<PlayerLoadout> = _loadout.asStateFlow()

    private val _selectedMode = MutableStateFlow(GameMode.CAMPAIGN)
    val selectedMode: StateFlow<GameMode> = _selectedMode.asStateFlow()

    private val _selectedWeather = MutableStateFlow(WeatherPreset.DAWN)
    val selectedWeather: StateFlow<WeatherPreset> = _selectedWeather.asStateFlow()

    private val _selectedDifficulty = MutableStateFlow(Difficulty.REGULAR)
    val selectedDifficulty: StateFlow<Difficulty> = _selectedDifficulty.asStateFlow()

    private val _bestKills = MutableStateFlow(0)
    val bestKills: StateFlow<Int> = _bestKills.asStateFlow()

    private val _bestWave = MutableStateFlow(1)
    val bestWave: StateFlow<Int> = _bestWave.asStateFlow()

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    private val _hud = MutableStateFlow(HudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    private var statsRecorded = false

    init {
        viewModelScope.launch {
            val s = prefs.settingsFlow.first()
            val l = prefs.loadoutFlow.first()
            _settings.value = s
            _loadout.value = l
            _bestKills.value = prefs.bestKillsFlow.first()
            _bestWave.value = prefs.bestWaveFlow.first()
            sim.settings = s
            sim.loadout = l
            audio.setVolume(s.audioVolume)
        }
    }

    fun navigate(target: AppScreen) {
        audio.playRadioBeep()
        _screen.value = target
    }

    fun selectMode(mode: GameMode) { _selectedMode.value = mode }
    fun selectWeather(w: WeatherPreset) { _selectedWeather.value = w }
    fun selectDifficulty(d: Difficulty) { _selectedDifficulty.value = d }

    fun selectOperator(op: OperatorId) {
        val next = _loadout.value.copy(operator = op)
        _loadout.value = next
        sim.loadout = next
        viewModelScope.launch { prefs.saveLoadout(next) }
    }

    fun selectPrimaryWeapon(wp: WeaponId) {
        val next = _loadout.value.copy(primaryWeapon = wp)
        _loadout.value = next
        sim.loadout = next
        viewModelScope.launch { prefs.saveLoadout(next) }
    }

    fun selectAttachment(att: OpticAttachment) {
        val next = _loadout.value.copy(attachment = att)
        _loadout.value = next
        sim.loadout = next
        viewModelScope.launch { prefs.saveLoadout(next) }
    }

    fun applyQualityPreset(q: GraphicsQuality) {
        updateSettings(
            _settings.value.copy(
                quality = q,
                shadowsEnabled = q.shadowsEnabled,
                reflectionsEnabled = q.reflectionsEnabled,
                bloomEnabled = q.bloomEnabled,
                volumetricsEnabled = q.volumetricsEnabled
            )
        )
    }

    fun updateSettings(next: GameSettings) {
        _settings.value = next
        sim.settings = next
        audio.setVolume(next.audioVolume)
        viewModelScope.launch { prefs.saveSettings(next) }
    }

    fun deployMatch() {
        statsRecorded = false
        _paused.value = false
        sim.startMatch(
            _selectedMode.value,
            _selectedWeather.value,
            _selectedDifficulty.value,
            _loadout.value,
            _settings.value
        )
        audio.setMuted(false)
        _hud.value = sim.buildHudSnapshot(60, _settings.value.quality.renderScale)
        _screen.value = AppScreen.PLAYING
    }

    fun togglePause() {
        val next = !_paused.value
        _paused.value = next
        sim.paused = next
    }

    fun exitToMenu() {
        _paused.value = false
        sim.paused = false
        _screen.value = AppScreen.MENU
    }

    fun onHudSnapshot(snapshot: HudSnapshot) {
        _hud.value = snapshot
        if (!statsRecorded && snapshot.matchResult != MatchResult.ACTIVE) {
            statsRecorded = true
            viewModelScope.launch {
                prefs.recordMatchStats(snapshot.kills, snapshot.wave)
                _bestKills.value = maxOf(_bestKills.value, snapshot.kills)
                _bestWave.value = maxOf(_bestWave.value, snapshot.wave)
            }
        }
    }

    fun hapticPulse(durationMs: Long = 16L) {
        try {
            val ctx = getApplication<Application>()
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs)
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onCleared() {
        super.onCleared()
        audio.release()
    }
}
