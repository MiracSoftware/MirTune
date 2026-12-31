package com.mir.mirtune

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

/** Hızlı paneldeki tuşa basılı tutunca açılan küçük menü. */
class PanelActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Repo.load(this)
        setContent {
            QuickPanel(
                onChange = { Repo.update(this, it) },
                onPower = { on -> if (on) EqService.start(this) else EqService.stop(this) },
                onOpenApp = {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    finish()
                },
                onClose = ::finish,
            )
        }
    }
}
