package com.v2ray.ang.handler

import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Server-driven claim-traffic promo copy (v0.3.8): the amount on the
 * claim button and in the 1G welcome dialog is no longer hardcoded.
 *
 * Source order on every refresh:
 *   1. GET https://bot.lulaoshi.cc/app/promo-config (bot-owned)
 *   2. GET https://lulaoshi.cc/app-promo.json (static fallback file
 *      with the same fields, editable without touching the bot)
 *   3. last good response cached in MMKV
 *   4. built-in date-aware default (50G 新年福利 until
 *      2027-01-07 24:00 Beijing, 10G after) — see [PromoConfigLogic]
 *
 * Refreshed at app startup and whenever the claim button composes
 * (Settings / About entry). Failures are silent and keep whatever is
 * already showing. The claim deep link is unchanged.
 */
object PromoConfigManager {

    private const val PROMO_CONFIG_URL = "https://bot.lulaoshi.cc/app/promo-config"
    private const val PROMO_FALLBACK_URL = "https://lulaoshi.cc/app-promo.json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var refreshing = false

    /**
     * Current effective promo for rendering. Starts from the cached
     * config (or the built-in default) so the first frame is already
     * correct offline; [refresh] swaps in the server values.
     */
    private val _current = MutableStateFlow(
        PromoConfigLogic.effective(
            loadCached() ?: PromoConfigLogic.defaultConfig(),
            System.currentTimeMillis(),
        )
    )
    val current: StateFlow<PromoConfigLogic.EffectivePromo> = _current.asStateFlow()

    /** Fire-and-forget refresh; safe to call on every page entry. */
    fun refresh() {
        synchronized(this) {
            if (refreshing) return
            refreshing = true
        }
        scope.launch {
            try {
                (debugMockConfig()
                    ?: fetchFirst(listOf(PROMO_CONFIG_URL, PROMO_FALLBACK_URL)))?.let { raw ->
                    parse(raw)?.let { config ->
                        MmkvManager.encodeSettings(AppConfig.PREF_PROMO_CONFIG_JSON, raw)
                        _current.value = PromoConfigLogic.effective(
                            config, System.currentTimeMillis()
                        )
                        LogUtil.i(
                            AppConfig.TAG,
                            "promo config amount=${_current.value.amountGB}G " +
                                "label=${_current.value.promoLabel}"
                        )
                    }
                }
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "promo config refresh failed: ${e.message}")
            } finally {
                synchronized(this@PromoConfigManager) { refreshing = false }
            }
        }
    }

    /**
     * Emulator-verification hook (debug builds only): when
     * files/promo_config_mock.json exists (written via run-as in CI,
     * no UI can create it), refresh renders that config instead of
     * the network, so amount changes can be screenshot-verified
     * without touching the live server config. Display copy only;
     * the claim deep link is unaffected.
     */
    private fun debugMockConfig(): String? {
        if (!BuildConfig.DEBUG) return null
        return try {
            val file = AngApplication.application.filesDir
                .resolve("promo_config_mock.json")
            file.takeIf { it.isFile }?.readText()?.takeIf { parse(it) != null }
        } catch (e: Exception) {
            null
        }
    }

    private fun fetchFirst(urls: List<String>): String? {
        for (url in urls) {
            val body = HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = "$url?t=${System.currentTimeMillis()}",
                    timeout = 6000,
                )
            )
            if (!body.isNullOrBlank() && parse(body) != null) return body
        }
        return null
    }

    private fun loadCached(): PromoConfigLogic.PromoConfig? =
        MmkvManager.decodeSettingsString(AppConfig.PREF_PROMO_CONFIG_JSON, "")
            ?.takeIf { it.isNotBlank() }
            ?.let { parse(it) }

    /** Tolerant parse: unknown/missing fields never break rendering. */
    fun parse(raw: String): PromoConfigLogic.PromoConfig? {
        return try {
            val json = JSONObject(raw)
            // Accept a wrapping {"data": {...}} / {"promo": {...}} too.
            val root = when {
                json.has("amountGB") || json.has("buttonText") -> json
                json.optJSONObject("data") != null -> json.optJSONObject("data")!!
                json.optJSONObject("promo") != null -> json.optJSONObject("promo")!!
                else -> json
            }
            PromoConfigLogic.fromFields(
                amountGB = root.opt("amountGB") ?: root.opt("amountGb")
                    ?: root.opt("amount"),
                buttonText = root.optString("buttonText", "").ifBlank { null },
                promoLabel = root.optString("promoLabel", "").ifBlank {
                    root.optString("label", "").ifBlank { null }
                },
                deadlineISO = root.optString("deadlineISO", "").ifBlank {
                    root.optString("deadline", "").ifBlank { null }
                },
                nextAmountGB = root.opt("nextAmountGB") ?: root.opt("nextAmountGb")
                    ?: root.opt("nextAmount"),
            )
        } catch (e: Exception) {
            null
        }
    }
}
