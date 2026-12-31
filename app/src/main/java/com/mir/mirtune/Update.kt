package com.mir.mirtune

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** GitHub deposu, "sahip/ad". */
const val UPDATE_REPO = "MiracSoftware/MirTune"

data class Release(val version: String, val apkUrl: String)

data class UpdateState(
    val release: Release? = null, // yalnızca yüklü olandan yeniyse dolu
    val busy: Boolean = false,
    val message: String? = null,
)

/** "v1.10" > "1.9": sürümler sayı sayı karşılaştırılır. */
fun isNewer(tag: String, current: String): Boolean {
    fun parts(v: String) = v.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
    val a = parts(tag)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (diff != 0) return diff > 0
    }
    return false
}

fun installedVersion(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"

object Updater {
    val state = MutableStateFlow(UpdateState())

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "MirTune")
    }

    /** Son GitHub sürümüne bakar; ağ yoksa veya sürüm yoksa sessizce geçer. */
    suspend fun check(c: Context) {
        if (UPDATE_REPO.isEmpty() || state.value.busy) return
        val release = withContext(Dispatchers.IO) {
            try {
                val json = open("https://api.github.com/repos/$UPDATE_REPO/releases/latest")
                    .inputStream.bufferedReader().use { JSONObject(it.readText()) }
                val assets = json.getJSONArray("assets")
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.getString("name").endsWith(".apk") }
                val tag = json.getString("tag_name")
                if (apk == null || !isNewer(tag, installedVersion(c))) null
                else Release(tag.removePrefix("v"), apk.getString("browser_download_url"))
            } catch (e: Exception) {
                Log.w("MirTune", "Güncelleme denetlenemedi", e)
                null
            }
        } ?: return
        state.value = UpdateState(release)
    }

    /** APK'yi indirip sistem kurucusuna verir. İmzası farklı bir APK'yi Android kurmaz. */
    suspend fun install(c: Context) {
        val release = state.value.release ?: return
        if (state.value.busy) return
        if (!c.packageManager.canRequestPackageInstalls()) {
            state.value = UpdateState(release, message = "Açılan ekranda izin ver, sonra Güncelle'ye tekrar bas.")
            c.startActivity(
                Intent(ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        state.value = UpdateState(release, busy = true, message = "İndiriliyor…")
        try {
            withContext(Dispatchers.IO) { write(c.applicationContext, release) }
            state.value = UpdateState(release, message = "Kurulum onayı bekleniyor.")
        } catch (e: IOException) {
            Log.w("MirTune", "Güncelleme indirilemedi", e)
            state.value = UpdateState(release, message = "İndirilemedi. İnterneti denetleyip tekrar dene.")
        }
    }

    private fun write(c: Context, release: Release) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(c.packageName)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                open(release.apkUrl).inputStream.use { input ->
                    session.openWrite("mirtune.apk", 0, -1).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val result = PendingIntent.getBroadcast(
                    c, id, Intent(c, InstallReceiver::class.java),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                session.commit(result.intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        }
    }

    /** Uygulama kapalıyken (ekolayzer açıkken) yeni sürüm bulunursa bildirim gösterir. */
    fun notifyIfAvailable(c: Context) {
        val release = state.value.release ?: return
        val manager = c.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("update", "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(c, 3, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            2,
            Notification.Builder(c, "update")
                .setSmallIcon(R.drawable.ic_eq)
                .setContentTitle("MirTune ${release.version} hazır")
                .setContentText("Güncellemek için dokun.")
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** Kurucunun yanıtı: onay ekranını açar veya hatayı gösterir. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            Updater.state.value = Updater.state.value.copy(busy = false, message = "Kurulum tamamlanmadı.")
        }
    }
}
