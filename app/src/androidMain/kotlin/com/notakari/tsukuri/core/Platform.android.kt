package com.notakari.tsukuri.core

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.webkit.WebView
import com.notakari.hashiri.browser.BrowserBroker
import com.notakari.hashiri.browser.WebViewRenderPageFactory
import com.notakari.hashiri.jar.PictureTool
import com.notakari.tsukuri.core.auto.Shade
import com.notakari.tsukuri.core.blocks.PickWindow
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// The app itself, which files, notices and web views are asked from. Set before anything else runs.
@SuppressLint("StaticFieldLeak")
object AndroidSystem {
    lateinit var app: Context
        private set

    // Asks the person for a permission and tells the answer, set while the app is on screen.
    var ask: ((permission: String, after: (Boolean) -> Unit) -> Unit)? = null

    fun start(context: Context) {
        app = context.applicationContext
        Alerts.desktop = ::notice
    }

    private fun notice(title: String, text: String) {
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("checks", "Source checks", NotificationManager.IMPORTANCE_DEFAULT))
        val note = Notification.Builder(app, "checks").setSmallIcon(android.R.drawable.stat_notify_error).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).build()
        val show = { runCatching { manager.notify(1, note) } }
        if (manager.areNotificationsEnabled()) show() else if (Build.VERSION.SDK_INT >= 33) ask?.invoke(Manifest.permission.POST_NOTIFICATIONS) { yes -> if (yes) show() }
    }
}

actual object Platform {
    actual val phone: Boolean = true

    actual val mac: Boolean = false

    actual val data: File get() = AndroidSystem.app.filesDir

    // The app's folder on the shared storage, which a cable to a computer can reach.
    // An older version called it repos, and what is in there stays.
    actual val workspace: File
        get() {
            val home = AndroidSystem.app.getExternalFilesDir(null) ?: AndroidSystem.app.filesDir
            return File(home, "repos").takeIf { !it.list().isNullOrEmpty() } ?: File(home, "Tsukuri").apply { mkdirs() }
        }

    actual val version: String
        get() = runCatching { AndroidSystem.app.packageManager.getPackageInfo(AndroidSystem.app.packageName, 0).versionName }.getOrNull() ?: "dev build"

    actual val system: String get() = "Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}, ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}"

    private val homeAsk = Mutex()
    private var askedHome = false

    actual suspend fun allowHome() {
        if (Build.VERSION.SDK_INT < 37) return
        homeAsk.withLock {
            val app = AndroidSystem.app
            if (askedHome || app.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) return
            val ask = AndroidSystem.ask ?: return
            askedHome = true
            suspendCancellableCoroutine { waiting -> ask(Manifest.permission.ACCESS_LOCAL_NETWORK) { if (waiting.isActive) waiting.resume(Unit) } }
        }
    }

    actual fun shade(bytes: ByteArray): Shade? = runCatching {
        val map = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val dots = IntArray(map.width * map.height)
        map.getPixels(dots, 0, map.width, 0, 0, map.width, map.height)
        val light = ByteArray(dots.size) { i -> ((Color.red(dots[i]) * 3 + Color.green(dots[i]) * 6 + Color.blue(dots[i])) / 10).toByte() }
        Shade(map.width, map.height, light).also { map.recycle() }
    }.getOrNull()

    actual fun asPng(bytes: ByteArray): ByteArray? = null

    actual val showsEveryPicture: Boolean = true

    actual val pictures: PictureTool? = null
}

// A phone has no trash for the files of an app, so Tsukuri keeps its own.
actual object Trash {
    actual val name: String = "trash of Tsukuri"

    private val folder: File get() = File(Platform.data, "trash").apply { mkdirs() }

    actual fun available(): Boolean = true

    actual fun move(file: File): Boolean {
        val place = File(folder, "${System.currentTimeMillis()}-${file.name}")
        return file.renameTo(place) || (file.copyRecursively(place) && file.deleteRecursively())
    }
}

actual object BrowserSystem {
    private val engine by lazy { WebView.getCurrentWebViewPackage() }

    actual val broker: BrowserBroker? by lazy {
        if (engine == null) null else BrowserBroker(WebViewRenderPageFactory(AndroidSystem.app), SolveWindow)
    }

    actual val missing: String? get() = if (engine == null) "This device has no Android System WebView. Get it from the app store" else null

    actual val about: String? get() = engine?.let { "${it.packageName} ${it.versionName}" }

    actual val hasWindow: Boolean = false

    actual fun window(): PickWindow? = null
}
