package com.v2ray.ang.handler

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Pure logic for the server-driven claim-traffic promo (v0.3.8).
 *
 * The amount shown on the claim button / welcome dialog comes from
 * GET https://bot.lulaoshi.cc/app/promo-config (fallback static file
 * https://lulaoshi.cc/app-promo.json), cached locally, with a
 * date-aware built-in default when neither is reachable:
 * 50G New Year promo until 2027-01-07 24:00 Beijing time, 10G after.
 * Changing the amount server-side needs no app release; the claim
 * deep link itself (claim50g) is unchanged.
 *
 * Server fields (all optional, parsed tolerantly):
 *   amountGB      current claim amount, e.g. 50
 *   buttonText    full button label, e.g. "🎁 领 50G 流量"
 *   promoLabel    short campaign label, e.g. "新年福利"
 *   deadlineISO   when amountGB stops applying, e.g.
 *                 "2027-01-07T24:00:00+08:00" (24:00 tolerated)
 *   nextAmountGB  amount after the deadline, e.g. 10
 *
 * A cached config flips to nextAmountGB by itself once the deadline
 * passes, so a stale cache (or a server that has not switched yet)
 * never keeps promising the old amount.
 */
object PromoConfigLogic {

    data class PromoConfig(
        val amountGB: Int,
        val buttonText: String? = null,
        val promoLabel: String? = null,
        val deadlineISO: String? = null,
        val nextAmountGB: Int? = null,
    )

    /** What the UI should render right now. */
    data class EffectivePromo(
        val amountGB: Int,
        /** Server button label, only when it still matches [amountGB]. */
        val buttonText: String?,
        val promoLabel: String?,
    )

    const val DEFAULT_AMOUNT_GB = 50
    const val DEFAULT_NEXT_AMOUNT_GB = 10
    const val DEFAULT_PROMO_LABEL = "新年福利"
    const val DEFAULT_DEADLINE_ISO = "2027-01-07T24:00:00+08:00"

    private val BEIJING: ZoneId = ZoneId.of("Asia/Shanghai")

    /** Built-in default, itself date-aware via [effective]. */
    fun defaultConfig(): PromoConfig = PromoConfig(
        amountGB = DEFAULT_AMOUNT_GB,
        buttonText = null,
        promoLabel = DEFAULT_PROMO_LABEL,
        deadlineISO = DEFAULT_DEADLINE_ISO,
        nextAmountGB = DEFAULT_NEXT_AMOUNT_GB,
    )

    /**
     * Build a config from already-extracted raw field values (numbers
     * may arrive as strings). Returns null when there is no usable
     * amount, so callers fall back to cache/default instead of
     * rendering garbage.
     */
    fun fromFields(
        amountGB: Any?,
        buttonText: String?,
        promoLabel: String?,
        deadlineISO: String?,
        nextAmountGB: Any?,
    ): PromoConfig? {
        val amount = parseAmount(amountGB) ?: return null
        return PromoConfig(
            amountGB = amount,
            buttonText = buttonText?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
            promoLabel = promoLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(200),
            deadlineISO = deadlineISO?.trim()?.takeIf { it.isNotEmpty() },
            nextAmountGB = parseAmount(nextAmountGB),
        )
    }

    private fun parseAmount(value: Any?): Int? {
        val number = when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().removeSuffix("G").removeSuffix("g")
                .trim().toDoubleOrNull()
            else -> null
        } ?: return null
        val amount = number.toInt()
        return amount.takeIf { it in 1..100_000 }
    }

    /** Deadline as epoch millis, or null when absent/unparseable. */
    fun deadlineMillis(deadlineISO: String?): Long? {
        val raw = deadlineISO?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Epoch millis / seconds as a bare number.
        raw.toLongOrNull()?.let { value ->
            return when {
                value > 100_000_000_000L -> value
                value > 100_000_000L -> value * 1000L
                else -> null
            }
        }
        // "2027-01-07T24:00:00+08:00" — 24:00 means end of that day,
        // which strict ISO parsers reject; normalize to next midnight.
        val dayEnd = Regex(
            """^(\d{4}-\d{2}-\d{2})[T ]24:00(?::00(?:\.0+)?)?\s*(Z|[+-]\d{2}:?\d{2})?$"""
        ).matchEntire(raw)
        if (dayEnd != null) {
            return try {
                val date = LocalDate.parse(dayEnd.groupValues[1]).plusDays(1)
                val offset = parseOffset(dayEnd.groupValues[2])
                date.atStartOfDay().toInstant(offset).toEpochMilli()
            } catch (e: Exception) {
                null
            }
        }
        try {
            return OffsetDateTime.parse(raw.replace(' ', 'T')).toInstant().toEpochMilli()
        } catch (e: Exception) {
            // fall through
        }
        try {
            return Instant.parse(raw).toEpochMilli()
        } catch (e: Exception) {
            // fall through
        }
        // No offset: read as Beijing wall time (campaigns are set in
        // Beijing time), e.g. "2027-01-07T23:59:59" or "2027-01-07".
        return try {
            val normalized = raw.replace(' ', 'T')
            val dateTime = if (normalized.length == 10) {
                LocalDate.parse(normalized).atStartOfDay()
            } else {
                LocalDateTime.parse(normalized)
            }
            dateTime.atZone(BEIJING).toInstant().toEpochMilli()
        } catch (e: Exception) {
            null
        }
    }

    private fun parseOffset(raw: String): ZoneOffset {
        if (raw.isEmpty()) return ZoneOffset.ofHours(8)
        if (raw == "Z") return ZoneOffset.UTC
        val sign = if (raw.startsWith("-")) -1 else 1
        val digits = raw.drop(1).replace(":", "")
        val hours = digits.take(2).toInt()
        val minutes = digits.drop(2).take(2).toIntOrNull() ?: 0
        return ZoneOffset.ofHoursMinutes(sign * hours, sign * minutes)
    }

    /**
     * Resolve what to show at [nowMillis]. Past the deadline the
     * amount switches to nextAmountGB (when present and different),
     * the campaign label drops, and a server button label that still
     * names the old amount is discarded so the UI regenerates it from
     * the localized template.
     */
    fun effective(config: PromoConfig, nowMillis: Long): EffectivePromo {
        val deadline = deadlineMillis(config.deadlineISO)
        val pastDeadline = deadline != null && nowMillis >= deadline
        val next = config.nextAmountGB
        return if (pastDeadline && next != null && next != config.amountGB) {
            EffectivePromo(amountGB = next, buttonText = null, promoLabel = null)
        } else {
            EffectivePromo(
                amountGB = config.amountGB,
                // Keep the server label unless it names a different
                // amount than the one actually on offer.
                buttonText = config.buttonText?.takeIf {
                    mentionsAmount(it, config.amountGB) ||
                        !Regex("""\d+\s*[Gg](?![A-Za-z])""").containsMatchIn(it)
                },
                promoLabel = if (pastDeadline) null else config.promoLabel,
            )
        }
    }

    /** True when [text] contains the amount as e.g. "50G" / "50 G". */
    fun mentionsAmount(text: String, amountGB: Int): Boolean =
        Regex("""(?<!\d)$amountGB\s*[Gg](?![A-Za-z])""").containsMatchIn(text)
}
