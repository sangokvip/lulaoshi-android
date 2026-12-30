package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LulaoshiImportLogicTest {

    @Test
    fun infoNodeRemarksAreSkipped() {
        assertTrue(LulaoshiImportLogic.isInfoNodeRemarks("剩余流量：0.83 GB"))
        assertTrue(LulaoshiImportLogic.isInfoNodeRemarks("到期时间：2027-01-01"))
        assertTrue(LulaoshiImportLogic.isInfoNodeRemarks("共享检测：请勿共享账号"))
        assertTrue(LulaoshiImportLogic.isInfoNodeRemarks("Traffic remaining: 1 GB"))
        assertTrue(LulaoshiImportLogic.isInfoNodeRemarks(""))
        assertTrue(LulaoshiImportLogic.isInfoNodeRemarks(null))
        assertFalse(LulaoshiImportLogic.isInfoNodeRemarks("🇭🇰 香港 01"))
        assertFalse(LulaoshiImportLogic.isInfoNodeRemarks("🇯🇵 东京-直出"))
        assertFalse(LulaoshiImportLogic.isInfoNodeRemarks("🇺🇸 Los Angeles 02"))
    }

    @Test
    fun lulaoshiSubscriptionIdentityIgnoresDomain() {
        val a = LulaoshiImportLogic.subscriptionIdentity(
            "https://go2.lulaoshi.cc/sub/abc-123"
        )
        val b = LulaoshiImportLogic.subscriptionIdentity(
            "https://go.910.lol/sub/abc-123/"
        )
        assertEquals(a, b)
        val other = LulaoshiImportLogic.subscriptionIdentity(
            "https://go2.lulaoshi.cc/sub/def-456"
        )
        assertTrue(a != other)
        // Non-Lulaoshi links keep their full URL as identity.
        assertEquals(
            "https://example.com/sub/abc-123",
            LulaoshiImportLogic.subscriptionIdentity("https://example.com/sub/abc-123/"),
        )
    }

    @Test
    fun trialSubscriptionMatchedByPathAcrossDomains() {
        assertEquals(
            "/sub/abc-123",
            LulaoshiImportLogic.subscriptionPath("https://go6.lulaoshi.cc/sub/abc-123"),
        )
        assertNull(LulaoshiImportLogic.subscriptionPath(""))
        assertNull(LulaoshiImportLogic.subscriptionPath(null))
        assertTrue(
            LulaoshiImportLogic.isTrialSubscriptionUrl(
                "https://go.lulaoshi.cc/sub/abc-123", "/sub/abc-123"
            )
        )
        assertFalse(
            LulaoshiImportLogic.isTrialSubscriptionUrl(
                "https://go.lulaoshi.cc/sub/other", "/sub/abc-123"
            )
        )
        assertFalse(
            LulaoshiImportLogic.isTrialSubscriptionUrl(
                "https://go.lulaoshi.cc/sub/abc-123", null
            )
        )
    }

    @Test
    fun autoImportTrialDecision() {
        // First open, nothing imported yet.
        assertTrue(
            LulaoshiImportLogic.shouldAutoImportTrial(
                trialGroupPresent = false,
                trialDeletedByUser = false,
                trialImportedBefore = false,
                hasAnySubscription = false,
            )
        )
        // Trial group lost after a previous import: restore even when a
        // formal subscription exists.
        assertTrue(
            LulaoshiImportLogic.shouldAutoImportTrial(
                trialGroupPresent = false,
                trialDeletedByUser = false,
                trialImportedBefore = true,
                hasAnySubscription = true,
            )
        )
        // Formal-only user who never had the trial: never force-fed.
        assertFalse(
            LulaoshiImportLogic.shouldAutoImportTrial(
                trialGroupPresent = false,
                trialDeletedByUser = false,
                trialImportedBefore = false,
                hasAnySubscription = true,
            )
        )
        // Deliberately deleted: respected.
        assertFalse(
            LulaoshiImportLogic.shouldAutoImportTrial(
                trialGroupPresent = false,
                trialDeletedByUser = true,
                trialImportedBefore = true,
                hasAnySubscription = false,
            )
        )
        // Already present: nothing to do.
        assertFalse(
            LulaoshiImportLogic.shouldAutoImportTrial(
                trialGroupPresent = true,
                trialDeletedByUser = false,
                trialImportedBefore = true,
                hasAnySubscription = true,
            )
        )
    }
}
