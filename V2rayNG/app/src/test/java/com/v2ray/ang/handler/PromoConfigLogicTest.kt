package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

class PromoConfigLogicTest {

    // 2027-01-07 24:00 Beijing == 2027-01-08T00:00+08:00.
    private val deadline = Instant.parse("2027-01-07T16:00:00Z").toEpochMilli()
    private val before = deadline - 60_000L
    private val after = deadline + 60_000L

    @Test
    fun defaultIs50gNewYearBeforeDeadlineAnd10gAfter() {
        val config = PromoConfigLogic.defaultConfig()
        val early = PromoConfigLogic.effective(config, before)
        assertEquals(50, early.amountGB)
        assertEquals("新年福利", early.promoLabel)
        assertNull(early.buttonText)

        val late = PromoConfigLogic.effective(config, after)
        assertEquals(10, late.amountGB)
        assertNull(late.promoLabel)
        assertNull(late.buttonText)
    }

    @Test
    fun deadlineParses24HourFormAndVariants() {
        assertEquals(deadline, PromoConfigLogic.deadlineMillis("2027-01-07T24:00:00+08:00"))
        assertEquals(deadline, PromoConfigLogic.deadlineMillis("2027-01-07 24:00"))
        assertEquals(deadline, PromoConfigLogic.deadlineMillis("2027-01-08T00:00:00+08:00"))
        assertEquals(deadline, PromoConfigLogic.deadlineMillis("2027-01-07T16:00:00Z"))
        assertEquals(deadline, PromoConfigLogic.deadlineMillis(deadline.toString()))
        assertNull(PromoConfigLogic.deadlineMillis(null))
        assertNull(PromoConfigLogic.deadlineMillis(""))
        assertNull(PromoConfigLogic.deadlineMillis("not-a-date"))
    }

    @Test
    fun serverConfigRendersVerbatimBeforeDeadline() {
        val config = PromoConfigLogic.fromFields(
            amountGB = 88,
            buttonText = "🎁 领 88G 流量",
            promoLabel = "验证活动",
            deadlineISO = "2027-01-07T24:00:00+08:00",
            nextAmountGB = 10,
        )!!
        val effective = PromoConfigLogic.effective(config, before)
        assertEquals(88, effective.amountGB)
        assertEquals("🎁 领 88G 流量", effective.buttonText)
        assertEquals("验证活动", effective.promoLabel)
    }

    @Test
    fun staleCachedConfigFlipsToNextAmountAfterDeadline() {
        val config = PromoConfigLogic.fromFields(
            amountGB = 50,
            buttonText = "🎁 领 50G 流量",
            promoLabel = "新年福利",
            deadlineISO = "2027-01-07T24:00:00+08:00",
            nextAmountGB = 10,
        )!!
        val effective = PromoConfigLogic.effective(config, after)
        assertEquals(10, effective.amountGB)
        // Stale 50G label must not survive; UI regenerates from template.
        assertNull(effective.buttonText)
        assertNull(effective.promoLabel)
    }

    @Test
    fun serverAlreadySwitchedAfterDeadlineKeepsItsLabel() {
        val config = PromoConfigLogic.fromFields(
            amountGB = 10,
            buttonText = "🎁 领 10G 流量",
            promoLabel = "新年福利",
            deadlineISO = "2027-01-07T24:00:00+08:00",
            nextAmountGB = 10,
        )!!
        val effective = PromoConfigLogic.effective(config, after)
        assertEquals(10, effective.amountGB)
        assertEquals("🎁 领 10G 流量", effective.buttonText)
        assertNull(effective.promoLabel)
    }

    @Test
    fun tolerantFieldParsing() {
        val config = PromoConfigLogic.fromFields(
            amountGB = "50G",
            buttonText = "  ",
            promoLabel = null,
            deadlineISO = null,
            nextAmountGB = "10",
        )!!
        assertEquals(50, config.amountGB)
        assertEquals(10, config.nextAmountGB)
        assertNull(config.buttonText)

        assertNull(
            PromoConfigLogic.fromFields(null, "🎁 领流量", null, null, null)
        )
        assertNull(
            PromoConfigLogic.fromFields(0, null, null, null, null)
        )
        assertNull(
            PromoConfigLogic.fromFields("abc", null, null, null, null)
        )
    }

    @Test
    fun buttonTextNamingAnotherAmountIsDiscarded() {
        val config = PromoConfigLogic.fromFields(
            amountGB = 10,
            buttonText = "🎁 领 50G 流量",
            promoLabel = null,
            deadlineISO = null,
            nextAmountGB = null,
        )!!
        assertNull(PromoConfigLogic.effective(config, before).buttonText)

        val noAmount = PromoConfigLogic.fromFields(
            amountGB = 10,
            buttonText = "🎁 免费领流量",
            promoLabel = null,
            deadlineISO = null,
            nextAmountGB = null,
        )!!
        assertEquals(
            "🎁 免费领流量",
            PromoConfigLogic.effective(noAmount, before).buttonText,
        )
    }
}
