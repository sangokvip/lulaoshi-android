package com.v2ray.ang.handler

import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * In-app update: version file + APK live on the stable lulaoshi.cc address
 * (Korea fast line), so checking/downloading works without a proxy.
 * app-version.json: {"versionCode":3,"versionName":"0.3.0","notes":"...",
 * "url":"https://lulaoshi.cc/lulaoshi.apk"}
 */
object UpdateCheckerManager {
    private const val VERSION_URL = "https://lulaoshi.cc/app-version.json"
    private const val APK_URL = "https://lulaoshi.cc/lulaoshi.apk"

    suspend fun checkForUpdate(includePreRelease: Boolean = false): CheckUpdateResult =
        withContext(Dispatchers.IO) {
            val response = HttpUtil.getUrlContent(
                UrlContentRequest(url = VERSION_URL, timeout = 8000)
            ) ?: throw IllegalStateException("Failed to get response")
            val json = JSONObject(response)
            val latestCode = json.optInt("versionCode", 0)
            val latestVersion = json.optString("versionName", "")
            LogUtil.i(
                "LulaoshiUpdate",
                "Latest $latestVersion ($latestCode), current ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
            if (latestCode > BuildConfig.VERSION_CODE) {
                CheckUpdateResult(
                    hasUpdate = true,
                    latestVersion = latestVersion,
                    releaseNotes = json.optString("notes", ""),
                    downloadUrl = json.optString("url", APK_URL).ifEmpty { APK_URL },
                    isPreRelease = false
                )
            } else {
                CheckUpdateResult(hasUpdate = false)
            }
        }
}
