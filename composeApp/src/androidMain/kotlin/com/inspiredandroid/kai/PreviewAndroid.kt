package com.inspiredandroid.kai

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.inspiredandroid.kai.shared.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

private const val CHANNEL = "kai_preview_jobs"
private val active = AtomicInteger()
private fun Context.notice(label: String, ongoing: Boolean): Notification {
    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "凯伊任务", NotificationManager.IMPORTANCE_LOW))
    val builder = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("凯伊").setContentText(label).setOngoing(ongoing).setAutoCancel(!ongoing)
    packageManager.getLaunchIntentForPackage(packageName)?.let {
        builder.setContentIntent(PendingIntent.getActivity(this, 9821, it, PendingIntent.FLAG_IMMUTABLE))
    }
    return builder.build()
}

class PreviewService : android.app.Service() {
    override fun onBind(intent: Intent?): android.os.IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(9821, notice("正在处理对话…", true))
            if (active.get() == 0) stopSelf(startId)
        } catch (_: Exception) { stopSelf(startId) }
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }
}

fun installPreview(context: Context) {
    val prefs = context.getSharedPreferences("chat_preview", Context.MODE_PRIVATE)
    PreviewHooks.showBudget.value = prefs.getBoolean("budget", true)
    val revision = mutableStateOf(0)
    val service = Intent(context, PreviewService::class.java)
    PreviewHooks.extract = { ext, bytes -> OfficePreview.read(context, ext, bytes) }
    PreviewHooks.begin = {
        active.incrementAndGet()
        try { context.startForegroundService(service) } catch (_: Exception) { }
        Unit
    }
    PreviewHooks.finish = { result ->
        if (active.decrementAndGet() == 0) runCatching { context.stopService(service) }
        if (result.isNotEmpty() && prefs.getBoolean("notify", false)) {
            runCatching {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(9822, context.notice(result, false))
            }
        }
        Unit
    }
    val file = File(context.noBackupFilesDir, "chat-bg.jpg")
    PreviewHooks.wallpaper = {
        val image by produceState<android.graphics.Bitmap?>(null, revision.value) {
            value = withContext(Dispatchers.IO) { if (file.exists()) BitmapFactory.decodeFile(file.path) else null }
        }
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.26f) }
    }
    PreviewHooks.folder = { receive -> FolderImport(receive) }
    PreviewHooks.controls = {
        var notify by remember { mutableStateOf(prefs.getBoolean("notify", false)) }
        fun setNotify(value: Boolean) { notify = value; prefs.edit().putBoolean("notify", value).apply() }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { setNotify(it) }
        var uri by remember { mutableStateOf<android.net.Uri?>(null) }
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri = it }
        LaunchedEffect(uri) {
            val source = uri ?: return@LaunchedEffect
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, opt) }
                    require(opt.outWidth > 0 && opt.outHeight > 0)
                    opt.inJustDecodeBounds = false
                    while (maxOf(opt.outWidth, opt.outHeight) / opt.inSampleSize.coerceAtLeast(1) > 1600) {
                        opt.inSampleSize = opt.inSampleSize.coerceAtLeast(1) * 2
                    }
                    val bitmap = requireNotNull(context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, opt) })
                    val tmp = File(file.parentFile, "chat-bg.tmp")
                    tmp.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it)) }
                    check(tmp.renameTo(file))
                }.isSuccess
            }
            if (ok) revision.value++ else android.widget.Toast.makeText(context, "无法读取背景图片", 0).show()
            uri = null
        }
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text("聊天与任务", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Row {
                TextButton(onClick = { pick.launch("image/*") }) { Text("选择聊天背景") }
                TextButton(onClick = { file.delete(); revision.value++ }) { Text("恢复默认") }
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("任务完成通知", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                Switch(checked = notify, onCheckedChange = { enabled ->
                    if (enabled && Build.VERSION.SDK_INT >= 33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else setNotify(enabled)
                })
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("上下文用量", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                Switch(checked = PreviewHooks.showBudget.value, onCheckedChange = {
                    PreviewHooks.showBudget.value = it
                    prefs.edit().putBoolean("budget", it).apply()
                })
            }
        }
    }
}
