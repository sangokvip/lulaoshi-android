package com.v2ray.ang.handler

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.entities.SubscriptionCache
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

    /**
     * Remember which /sub/<id> path is this device's trial subscription.
     * The host is not stored: domain failover rewrites it, the path is
     * the stable identity (v0.3.8).
     */
    fun rememberTrialSubscriptionUrl(url: String?) {
        val path = LulaoshiImportLogic.subscriptionPath(url) ?: return
        if (MmkvManager.decodeSettingsString(AppConfig.PREF_DEVICE_TRIAL_PATH, "") != path) {
            MmkvManager.encodeSettings(AppConfig.PREF_DEVICE_TRIAL_PATH, path)
        }
    }

    fun storedTrialPath(): String? =
        MmkvManager.decodeSettingsString(AppConfig.PREF_DEVICE_TRIAL_PATH, "")
            ?.takeIf { it.isNotBlank() }

    /**
     * The trial group currently in the subscription list, matched by the
     * stored path or, for installs from before the path was recorded, by
     * the path of the URL the server just returned ([freshUrl]).
     */
    fun findTrialSubscription(freshUrl: String? = null): SubscriptionCache? {
        val paths = listOfNotNull(
            storedTrialPath(),
            LulaoshiImportLogic.subscriptionPath(freshUrl),
        ).toSet()
        if (paths.isEmpty()) return null
        return MmkvManager.decodeSubscriptions().firstOrNull { cache ->
            LulaoshiImportLogic.subscriptionPath(cache.subscription.url) in paths
        }
    }

    fun isTrialSubscriptionUrl(url: String?): Boolean =
        LulaoshiImportLogic.isTrialSubscriptionUrl(url, storedTrialPath())

    /**
     * The user deliberately deleted the trial group: record it so startup
     * auto-restore respects the choice. Manual restore clears the flag.
     */
    fun markTrialDeletedIfMatches(url: String?) {
        if (isTrialSubscriptionUrl(url)) {
            MmkvManager.encodeSettings(AppConfig.PREF_DEVICE_TRIAL_DELETED, true)
        }
    }

    data class RestoreResult(val success: Boolean, val message: String? = null)

    /**
     * Manual "恢复 1G 试用订阅" (Settings/About, v0.3.8): re-register
     * (idempotent server-side, same trial, no extra traffic granted),
     * import it, land on the trial group with a server selected.
     * Blocking network + import work — run on IO.
     */
    fun restoreTrial(context: Context): RestoreResult {
        val trial = register(context)
            ?: return RestoreResult(false)
        val subUrl = trial.subscriptionUrl
        if (subUrl.isNullOrBlank()) {
            return RestoreResult(false, trial.message)
        }
        rememberTrialSubscriptionUrl(subUrl)
        val (_, countSub) = AngConfigManager.importBatchConfig(subUrl, "", false)
        val group = findTrialSubscription(subUrl)
        val hasServers = group != null &&
            MmkvManager.decodeServerList(group.guid).isNotEmpty()
        if (countSub <= 0 || group == null || !hasServers) {
            return RestoreResult(false, trial.message)
        }
        // importBatchConfig already activated the group; make sure even
        // when the group pre-existed with servers from an earlier import.
        AngConfigManager.activateSubscriptionGroup(group.guid)
        MmkvManager.encodeSettings(AppConfig.PREF_DEVICE_TRIAL_IMPORTED, true)
        MmkvManager.encodeSettings(AppConfig.PREF_DEVICE_TRIAL_DELETED, false)
        return RestoreResult(true)
    }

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
