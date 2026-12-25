package com.mivoo.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject

/**
 * The phone's own alerts (a store order, items running low…). Mivo's server decides who gets what and writes the words; the app asks the
 * phone's permission when the page says so, hands the page this phone's token, and says which alert was tapped.
 * Built without the Firebase values (README.ar.md) the app has no alerts and answers nothing, and the page hides their screen.
 */
object Alerts {
    val there get() = BuildConfig.FCM_APP.isNotEmpty()
    private val KIND = Regex("^[a-z]{2,12}$")
    /** the alert's kind in an intent, when a tapped alert opened the app */
    fun tapped(i: Intent?) = i?.getStringExtra("k")?.takeIf(KIND::matches)

    // order, guard and the queue make themselves heard; the rest wait quietly in the list
    private val kinds = listOf("order" to true, "low" to false, "due" to false, "night" to false, "guard" to true, "line" to true)
    private fun kept(c: Context) = c.getSharedPreferences("mivo", Context.MODE_PRIVATE)

    fun start(c: Context) {
        if (!there || FirebaseApp.getApps(c).isNotEmpty()) return
        FirebaseApp.initializeApp(c, FirebaseOptions.Builder().setProjectId(BuildConfig.FCM_PROJECT).setApplicationId(BuildConfig.FCM_APP)
            .setApiKey(BuildConfig.FCM_KEY).setGcmSenderId(BuildConfig.FCM_SENDER).build())
    }

    /** the kinds as the phone's settings list them, renamed when Mivo's language changes */
    fun channels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        c.getSystemService(NotificationManager::class.java).createNotificationChannels(kinds.map { (k, loud) ->
            NotificationChannel(k, Words.t("al.$k"), if (loud) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT)
                .apply { lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE }
        })
    }

    private fun granted(c: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** what the page is told: 'new' until the person turns alerts on in Mivo, 'on' with this phone's token, 'no' when the phone refuses them */
    fun state(a: MainActivity, tell: (JSONObject) -> Unit) {
        if (!there) return
        val ok = granted(a) && NotificationManagerCompat.from(a).areNotificationsEnabled()
        val said = JSONObject().put("t", "push").put("phone", "android").put("name", "${Build.MANUFACTURER.replaceFirstChar(Char::uppercase)} ${Build.MODEL}".take(40))
        when {
            !ok -> tell(said.put("state", if (Build.VERSION.SDK_INT >= 33 && !kept(a).getBoolean("alerts.asked", false)) "new" else "no"))
            !kept(a).getBoolean("alerts", false) -> tell(said.put("state", "new"))
            else -> { // without Google's services or the internet there is no token: the page hears 'on' alone and is told again next time
                channels(a)
                FirebaseMessaging.getInstance().token.addOnCompleteListener { r -> if (BuildConfig.DEBUG) android.util.Log.i("MivoAlerts", if (r.isSuccessful) "Google gave this phone its alerts number" else "no alerts number: ${r.exception}") // the tries only, never the number itself
                    said.put("state", "on"); if (r.isSuccessful) said.put("token", r.result); a.runOnUiThread { tell(said) } }
            }
        }
    }

    fun ask(a: MainActivity, tell: (JSONObject) -> Unit) {
        if (!there) return
        kept(a).edit { putBoolean("alerts", true) }
        channels(a)
        val again = Build.VERSION.SDK_INT >= 33 && (!kept(a).getBoolean("alerts.asked", false) || ActivityCompat.shouldShowRequestPermissionRationale(a, Manifest.permission.POST_NOTIFICATIONS))
        if (granted(a) || !again) { state(a, tell); return }
        kept(a).edit { putBoolean("alerts.asked", true) }
        a.allow(Manifest.permission.POST_NOTIFICATIONS) { state(a, tell) }
    }

    fun off(a: MainActivity, tell: (JSONObject) -> Unit) {
        if (!there) return
        kept(a).edit { putBoolean("alerts", false) }
        NotificationManagerCompat.from(a).cancelAll()
        FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener { a.runOnUiThread { state(a, tell) } }
    }

    fun settings(a: MainActivity, tell: (JSONObject) -> Unit) {
        a.whenBack = { state(a, tell) }
        val i = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", a.packageName, null))
        runCatching { a.startActivity(i) }
    }

    /** while the app is open the phone leaves showing the alert to the app */
    fun show(c: Context, kind: String, title: String, body: String, tag: String?) {
        if (!granted(c)) return
        channels(c)
        val k = kind.takeIf(KIND::matches) ?: return
        val open = PendingIntent.getActivity(c, k.hashCode(), Intent(c, MainActivity::class.java).putExtra("k", k), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val loud = kinds.firstOrNull { it.first == k }
        val n = NotificationCompat.Builder(c, loud?.first ?: "order").setSmallIcon(R.drawable.ic_alert).setColor(0xFF2F6BFF.toInt())
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (loud?.second != false) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(open).build()
        try { NotificationManagerCompat.from(c).notify(tag ?: k, 0, n) } catch (_: SecurityException) {}
    }
}

class AlertService : FirebaseMessagingService() {
    override fun onMessageReceived(m: RemoteMessage) {
        val n = m.notification ?: return
        Alerts.show(this, m.data["k"] ?: "test", n.title ?: getString(R.string.app_name), n.body ?: "", n.tag)
    }
    /** a new token is handed over when the app is next open, or at once if it is open now */
    override fun onNewToken(token: String) { MainActivity.open?.get()?.let { it.runOnUiThread { it.alertsChanged() } } }
}
