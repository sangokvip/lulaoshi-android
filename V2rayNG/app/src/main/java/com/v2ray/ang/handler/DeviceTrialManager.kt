package com.v2ray.ang.handler

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.util.LogUtil
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Device trial (v0.3.3): first open with no subscription auto-claims the
 * one-per-device 1G trial from POST https://bot.lulaoshi.cc/app/device-trial
 * and imports it. The machine code is SHA-256(ANDROID_ID) hex — the raw
 * ANDROID_ID never leaves the device, and no other identifiers are sent
 * (only app version / device model / Android version for the registry).
 * The endpoint is idempotent per device: repeat calls return the same
 * subscription (already_claimed) and refresh last-seen/version server-side,
 * so the app calls it on every launch; failures are silent.
 */
object DeviceTrialManager {

    private const val DEVICE_TRIAL_URL = "https://bot.lulaoshi.cc/app/device-trial"
    const val CLAIM50G_DEFAULT_URL = "https://t.me/Lusvpnbot_bot?start=claim50g"

    data class TrialResult(
        val ok: Boolean,
        val alreadyClaimed: Boolean,
        val subscriptionUrl: String?,
        val claim50gUrl: String?,
        val message: String?
    )

    /** Stored claim-50G deep link (with device code) or the plain one. */
    fun claim50gUrl(): String =
        MmkvManager.decodeSettingsString(AppConfig.PREF_CLAIM50G_URL, "")
            ?.takeIf { it.isNotBlank() } ?: CLAIM50G_DEFAULT_URL

    private fun deviceIdHash(context: Context): String? {
        val androidId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (e: Exception) {
            null
        }
        if (androidId.isNullOrBlank()) return null
        return MessageDigest.getInstance("SHA-256")
            .digest(androidId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /**
     * Register/refresh this device. Blocking network call — run on IO.
     * Returns null on any failure (offline, timeout, bad response) so the
     * caller can stay silent; a parsed server refusal (rate limited,
     * revoked) comes back with ok=false and its human message.
     */
    fun register(context: Context): TrialResult? {
        val deviceId = deviceIdHash(context) ?: return null
        val payload = JSONObject()
            .put("device_id", deviceId)
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("device_model", Build.MODEL ?: "")
            .put("android_version", Build.VERSION.RELEASE ?: "")
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(DEVICE_TRIAL_URL)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Connection", "close")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: return null
                val json = JSONObject(body)
                val claimUrl = json.optString("claim50g_url", "").takeIf { it.isNotBlank() }
                if (claimUrl != null) {
                    MmkvManager.encodeSettings(AppConfig.PREF_CLAIM50G_URL, claimUrl)
                }
                val result = TrialResult(
                    ok = json.optBoolean("ok", false),
                    alreadyClaimed = json.optBoolean("already_claimed", false),
                    subscriptionUrl = json.optString("subscription_url", "")
                        .takeIf { it.isNotBlank() && it != "null" },
                    claim50gUrl = claimUrl,
                    message = json.optString("message", "").takeIf { it.isNotBlank() }
                )
                LogUtil.w(
                    "LulaoshiTrial",
                    "device-trial ok=${result.ok} already=${result.alreadyClaimed} " +
                        "hasSub=${result.subscriptionUrl != null} http=${response.code}"
                )
                result
            }
        } catch (e: Exception) {
            LogUtil.w("LulaoshiTrial", "device-trial failed silently: ${e.message}")
            null
        }
    }
}
