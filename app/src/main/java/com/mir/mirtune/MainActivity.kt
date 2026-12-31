package com.mir.mirtune

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val askMicrophone =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) calibrate()
            else Calibrator.state.value = Calibration(message = "Kalibrasyon için mikrofon izni gerekiyor.")
        }

    private var pending: Settings? = null // mikrofon izni beklenen titreşim ayarı

    private val askForVibration =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val s = pending ?: return@registerForActivityResult
            pending = null
            if (granted) Repo.update(this, s)
        }

    private fun change(s: Settings) {
        val needsMic = (s.kick > 0f || s.sub > 0f) &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        if (needsMic) {
            pending = s
            askForVibration.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            Repo.update(this, s)
        }
    }

    private fun onAuto() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) calibrate()
        else askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun calibrate() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Calibrator.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Repo.load(this)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (intent.getBooleanExtra(EXTRA_START, false)) EqService.start(this)
        setContent {
            App(
                onChange = ::change,
                onPower = { on -> if (on) EqService.start(this) else EqService.stop(this) },
                onAddTile = ::addTile,
                onAuto = ::onAuto,
                onUndo = { Calibrator.undo(this) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { Updater.check(this@MainActivity) }
    }

    private fun addTile() {
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, EqTile::class.java),
            "MirTune",
            Icon.createWithResource(this, R.drawable.ic_eq),
            mainExecutor,
        ) { result ->
            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            ) {
                Repo.setTileAdded(this, true)
            }
        }
    }

    companion object {
        const val EXTRA_START = "start"
    }
}
