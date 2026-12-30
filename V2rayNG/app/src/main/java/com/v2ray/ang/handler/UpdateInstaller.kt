package com.v2ray.ang.handler

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/**
 * Shared in-app update download: fetch the APK to cache and launch the
 * system installer (asking for unknown-app install permission first when
 * needed). Falls back to opening the URL in a browser on any failure.
 * Used by the manual check-update screen and the startup update prompt.
 */
object UpdateInstaller {

    suspend fun downloadAndInstall(context: Context, url: String) {
        try {
            val apk = withContext(Dispatchers.IO) {
                val file = File(context.cacheDir, "lulaoshi-update.apk")
                URL(url).openStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                file
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.packageName)
                    )
                )
            }
            val uri = FileProvider.getUriForFile(
                context, context.packageName + ".cache", apk
            )
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            LogUtil.e("LulaoshiUpdate", "downloadAndInstall failed, opening browser", e)
            Utils.openUri(context, url)
        }
    }
}
