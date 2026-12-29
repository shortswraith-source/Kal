package com.example

import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppScreen
import com.example.ui.ArmoryScreen
import com.example.ui.DeployScreen
import com.example.ui.GameScreen
import com.example.ui.GameViewModel
import com.example.ui.MainMenuScreen
import com.example.ui.SettingsScreen
import com.example.ui.theme.IronVeilTheme

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        setContent {
            IronVeilTheme {
                val screen by vm.screen.collectAsStateWithLifecycle()
                val settings by vm.settings.collectAsStateWithLifecycle()
                val loadout by vm.loadout.collectAsStateWithLifecycle()
                val mode by vm.selectedMode.collectAsStateWithLifecycle()
                val weather by vm.selectedWeather.collectAsStateWithLifecycle()
                val difficulty by vm.selectedDifficulty.collectAsStateWithLifecycle()
                val bestKills by vm.bestKills.collectAsStateWithLifecycle()
                val bestWave by vm.bestWave.collectAsStateWithLifecycle()
                val paused by vm.paused.collectAsStateWithLifecycle()
                val hud by vm.hud.collectAsStateWithLifecycle()

                when (screen) {
                    AppScreen.MENU -> MainMenuScreen(
                        loadout = loadout,
                        settings = settings,
                        bestKills = bestKills,
                        bestWave = bestWave,
                        onQuickDeploy = { vm.deployMatch() },
                        onNavigate = { vm.navigate(it) }
                    )
                    AppScreen.DEPLOY -> DeployScreen(
                        mode = mode,
                        weather = weather,
                        difficulty = difficulty,
                        onSelectMode = { vm.selectMode(it) },
                        onSelectWeather = { vm.selectWeather(it) },
                        onSelectDifficulty = { vm.selectDifficulty(it) },
                        onLaunch = { vm.deployMatch() },
                        onBack = { vm.navigate(AppScreen.MENU) }
                    )
                    AppScreen.ARMORY -> ArmoryScreen(
                        loadout = loadout,
                        onSelectOperator = { vm.selectOperator(it) },
                        onSelectWeapon = { vm.selectPrimaryWeapon(it) },
                        onSelectAttachment = { vm.selectAttachment(it) },
                        onBack = { vm.navigate(AppScreen.MENU) }
                    )
                    AppScreen.SETTINGS -> SettingsScreen(
                        settings = settings,
                        onApplyPreset = { vm.applyQualityPreset(it) },
                        onUpdate = { vm.updateSettings(it) },
                        onBack = { vm.navigate(AppScreen.MENU) }
                    )
                    AppScreen.PLAYING -> GameScreen(
                        vm = vm,
                        hud = hud,
                        paused = paused
                    )
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    // Hardware Keyboard & Gamepad Support (WASD, Shift, Space, C, Q/E, R, F, G, 1/2, V, Arrow look)
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (vm.screen.value != AppScreen.PLAYING) return super.onKeyDown(keyCode, event)
        val inp = vm.sim.input
        return when (keyCode) {
            KeyEvent.KEYCODE_W -> { inp.moveY = 1f; true }
            KeyEvent.KEYCODE_S -> { inp.moveY = -1f; true }
            KeyEvent.KEYCODE_A -> { inp.moveX = -1f; true }
            KeyEvent.KEYCODE_D -> { inp.moveX = 1f; true }
            KeyEvent.KEYCODE_SHIFT_LEFT -> { inp.sprintHeld = true; true }
            KeyEvent.KEYCODE_SPACE -> { inp.triggerJump(); true }
            KeyEvent.KEYCODE_C -> { inp.crouchToggle = !inp.crouchToggle; true }
            KeyEvent.KEYCODE_Q -> { inp.leanTarget = -1f; true }
            KeyEvent.KEYCODE_E -> { inp.leanTarget = 1f; true }
            KeyEvent.KEYCODE_R -> { inp.triggerReload(); true }
            KeyEvent.KEYCODE_G -> { inp.triggerGrenade(); true }
            KeyEvent.KEYCODE_V -> { inp.triggerInspect(); true }
            KeyEvent.KEYCODE_F -> { inp.interactHeld = true; true }
            KeyEvent.KEYCODE_B -> { inp.triggerMelee(); true }
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2 -> { inp.triggerSwap(); true }
            KeyEvent.KEYCODE_J -> { inp.fireHeld = true; true }
            KeyEvent.KEYCODE_K -> { inp.adsHeld = true; true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { inp.addLookDelta(-4.5f, 0f); true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { inp.addLookDelta(4.5f, 0f); true }
            KeyEvent.KEYCODE_DPAD_UP -> { inp.addLookDelta(0f, 3.2f); true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { inp.addLookDelta(0f, -3.2f); true }
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_R1 -> { inp.fireHeld = true; true }
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_L1 -> { inp.adsHeld = true; true }
            KeyEvent.KEYCODE_BUTTON_A -> { inp.triggerJump(); true }
            KeyEvent.KEYCODE_BUTTON_X -> { inp.triggerReload(); true }
            KeyEvent.KEYCODE_BUTTON_Y -> { inp.triggerSwap(); true }
            KeyEvent.KEYCODE_BUTTON_B -> { inp.crouchToggle = !inp.crouchToggle; true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (vm.screen.value != AppScreen.PLAYING) return super.onKeyUp(keyCode, event)
        val inp = vm.sim.input
        return when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_S -> { inp.moveY = 0f; true }
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_D -> { inp.moveX = 0f; true }
            KeyEvent.KEYCODE_SHIFT_LEFT -> { inp.sprintHeld = false; true }
            KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_E -> { inp.leanTarget = 0f; true }
            KeyEvent.KEYCODE_F -> { inp.interactHeld = false; true }
            KeyEvent.KEYCODE_J -> { inp.fireHeld = false; true }
            KeyEvent.KEYCODE_K -> { inp.adsHeld = false; true }
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_R1 -> { inp.fireHeld = false; true }
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_L1 -> { inp.adsHeld = false; true }
            else -> super.onKeyUp(keyCode, event)
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent?): Boolean {
        if (event != null && vm.screen.value == AppScreen.PLAYING &&
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            val lx = deadzone(event.getAxisValue(MotionEvent.AXIS_X))
            val ly = -deadzone(event.getAxisValue(MotionEvent.AXIS_Y))
            val rx = deadzone(event.getAxisValue(MotionEvent.AXIS_Z))
            val ry = -deadzone(event.getAxisValue(MotionEvent.AXIS_RZ))
            vm.sim.input.moveX = lx
            vm.sim.input.moveY = ly
            if (rx != 0f || ry != 0f) vm.sim.input.addLookDelta(rx * 2.8f, ry * 2.2f)
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun deadzone(v: Float): Float = if (kotlin.math.abs(v) < 0.14f) 0f else v
}
