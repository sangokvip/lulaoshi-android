package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import java.net.URI

/**
 * Pure decision logic for the Lulaoshi import / device-trial flows
 * (v0.3.8). Kept free of Android and MMKV so it is unit-testable; the
 * callers in [AngConfigManager], [DeviceTrialManager] and MainActivity
 * supply the stored state.
 */
object LulaoshiImportLogic {

    // Subscription panels prepend bookkeeping entries (remaining traffic,
    // expiry, sharing checks, announcements) as fake servers. They must
    // never become the auto-selected node after an import.
    private val INFO_NODE_KEYWORDS = listOf(
        "剩余流量", "已用流量", "总流量", "流量：", "流量:", "到期", "过期时间",
        "共享检测", "请勿共享", "官网", "公告", "套餐", "重置", "距离下次",
        "traffic", "expire", "expiry", "remaining", "announcement",
    )

    fun isInfoNodeRemarks(remarks: String?): Boolean {
        val text = remarks?.trim().orEmpty()
        if (text.isEmpty()) return true
        val lower = text.lowercase()
        return INFO_NODE_KEYWORDS.any { lower.contains(it) }
    }

    /**
     * Identity of a subscription link: our backup domains serve the same
     * /sub/<id> path, so the same subscription imported via another domain
     * is the same group. Other links keep their full trimmed URL.
     */
    fun subscriptionIdentity(url: String): String {
        val trimmed = url.trim()
        return try {
            val uri = URI(trimmed)
            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path.orEmpty().trimEnd('/')
            if (host in AppConfig.LULAOSHI_SUB_HOSTS && path.startsWith("/sub/")) {
                "lulaoshi:$path"
            } else {
                trimmed.trimEnd('/')
            }
        } catch (e: Exception) {
            trimmed
        }
    }

    /** Path of a subscription URL (e.g. /sub/<id>), or null if unparsable. */
    fun subscriptionPath(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            URI(url.trim()).path?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    /** True when [url] is the device-trial subscription identified by [trialPath]. */
    fun isTrialSubscriptionUrl(url: String?, trialPath: String?): Boolean {
        if (url.isNullOrBlank() || trialPath.isNullOrBlank()) return false
        return subscriptionPath(url) == trialPath
    }

    /**
     * Whether startup should (re)import the 1G trial group: it is missing,
     * the user did not deliberately delete it, and either this install once
     * had it imported or the user has no subscription at all (first open).
     * A user with only a formal subscription is never force-fed a trial
     * group.
     */
    fun shouldAutoImportTrial(
        trialGroupPresent: Boolean,
        trialDeletedByUser: Boolean,
        trialImportedBefore: Boolean,
        hasAnySubscription: Boolean,
    ): Boolean {
        if (trialGroupPresent || trialDeletedByUser) return false
        return trialImportedBefore || !hasAnySubscription
    }
}
