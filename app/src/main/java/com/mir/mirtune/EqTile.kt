package com.mir.mirtune

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Hızlı ayarlar panelindeki aç/kapat kutucuğu. */
class EqTile : TileService() {
    override fun onTileAdded() = remember(true)

    override fun onTileRemoved() = remember(false)

    override fun onStartListening() {
        remember(true) // sistem yalnızca paneldeki tuşu dinletir
        render(Repo.status.value.running)
    }

    private fun remember(added: Boolean) {
        Repo.load(this)
        Repo.setTileAdded(this, added)
    }

    override fun onClick() {
        if (Repo.status.value.running) {
            EqService.stop(this)
            render(false)
            return
        }
        try {
            EqService.start(this)
            render(true)
        } catch (e: IllegalStateException) {
            // Sistem arka plandan başlatmaya izin vermezse uygulamayı aç.
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_START, true)
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        }
    }

    private fun render(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (on) "Açık" else "Kapalı"
        tile.updateTile()
    }
}
