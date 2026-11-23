package kr.ac.ssu.learningschedule.core.preferences

import java.time.Duration
import java.time.Instant
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarValidationError
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadlineHealthBarCalculatorTest {

    private val now = Instant.parse("2026-11-23T00:00:00Z")
    private val defaultPolicy = DeadlineHealthBarPolicy.DEFAULT

    @Test
    fun missingDeadlineReturnsNoDeadlineWithoutBar() {
        val result = DeadlineHealthBarCalculator.evaluate(dueAt = null, now = now, policy = defaultPolicy)

        assertEquals(DeadlineHealthStatus.NO_DEADLINE, result.status)
        assertNull(result.remainingDuration)
        assertNull(result.remainingRatio)
        assertNull(result.remainingPercentRounded)
        assertFalse(result.shouldRenderBar)
    }

    @Test
    fun pastDueReturnsPastDueWithZeroRatioAndDoesNotImplyCompletion() {
        val result = DeadlineHealthBarCalculator.evaluate(
            dueAt = now.minusSeconds(1),
            now = now,
            policy = defaultPolicy
        )

        assertEquals(DeadlineHealthStatus.PAST_DUE, result.status)
        assertEquals(0f, result.remainingRatio)
        assertEquals(0, result.remainingPercentRounded)
        assertTrue(result.shouldRenderBar)
    }

    @Test
    fun defaultPolicyBoundariesAt24h72hAnd168hAreExact() {
        // Exact deadline (0s) remains urgent (not expired), consistent with M2.3 deadline policy.
        val exactNow = DeadlineHealthBarCalculator.evaluate(now, now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.URGENT, exactNow.status)
        assertEquals(0f, exactNow.remainingRatio!!, 0.0001f)

        // 24h exact -> URGENT
        val at24h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(24)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.URGENT, at24h.status)
        assertEquals(24f / 168f, at24h.remainingRatio!!, 0.0001f)
        assertEquals(14, at24h.remainingPercentRounded)

        // 24h + 1s -> WARNING
        val after24h = DeadlineHealthBarCalculator.evaluate(
            now.plus(Duration.ofHours(24)).plusSeconds(1),
            now,
            defaultPolicy
        )
        assertEquals(DeadlineHealthStatus.WARNING, after24h.status)

        // 48h (Figma S08 preview sample) -> WARNING, ~29%
        val at48h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(48)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.WARNING, at48h.status)
        assertEquals(48f / 168f, at48h.remainingRatio!!, 0.0001f)
        assertEquals(29, at48h.remainingPercentRounded)

        // 72h exact -> WARNING
        val at72h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(72)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.WARNING, at72h.status)
        assertEquals(72f / 168f, at72h.remainingRatio!!, 0.0001f)
        assertEquals(43, at72h.remainingPercentRounded)

        // 72h + 1s -> SAFE
        val after72h = DeadlineHealthBarCalculator.evaluate(
            now.plus(Duration.ofHours(72)).plusSeconds(1),
            now,
            defaultPolicy
        )
        assertEquals(DeadlineHealthStatus.SAFE, after72h.status)

        // 168h exact -> SAFE, 100%
        val at168h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(168)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.SAFE, at168h.status)
        assertEquals(1f, at168h.remainingRatio!!, 0.0001f)
        assertEquals(100, at168h.remainingPercentRounded)

        // > 168h -> clamped to 100%
        val above168h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(240)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.SAFE, above168h.status)
        assertEquals(1f, above168h.remainingRatio!!, 0.0001f)
        assertEquals(100, above168h.remainingPercentRounded)
    }

    @Test
    fun customPolicyRecomputesStatusAndClampedRatio() {
        val custom = DeadlineHealthBarPolicy(
            urgentThresholdHours = 12,
            warningThresholdHours = 48,
            maxDurationHours = 120
        )

        val at48h = DeadlineHealthBarCalculator.evaluateRemaining(Duration.ofHours(48), custom)
        assertEquals(DeadlineHealthStatus.WARNING, at48h.status)
        assertEquals(48f / 120f, at48h.remainingRatio!!, 0.0001f)
        assertEquals(40, at48h.remainingPercentRounded)

        val at12h = DeadlineHealthBarCalculator.evaluateRemaining(Duration.ofHours(12), custom)
        assertEquals(DeadlineHealthStatus.URGENT, at12h.status)
    }

    @Test
    fun policyValidationEnforcesStrictOrderingAndBounds() {
        assertNull(DeadlineHealthBarPolicy.validate(24, 72, 168))
        assertEquals(
            DeadlineHealthBarValidationError.NON_POSITIVE_VALUE,
            DeadlineHealthBarPolicy.validate(0, 72, 168)
        )
        assertEquals(
            DeadlineHealthBarValidationError.NON_POSITIVE_VALUE,
            DeadlineHealthBarPolicy.validate(-6, 72, 168)
        )
        assertEquals(
            DeadlineHealthBarValidationError.URGENT_NOT_LESS_THAN_WARNING,
            DeadlineHealthBarPolicy.validate(72, 72, 168)
        )
        assertEquals(
            DeadlineHealthBarValidationError.URGENT_NOT_LESS_THAN_WARNING,
            DeadlineHealthBarPolicy.validate(96, 72, 168)
        )
        assertEquals(
            DeadlineHealthBarValidationError.WARNING_NOT_LESS_THAN_MAX_DURATION,
            DeadlineHealthBarPolicy.validate(24, 168, 168)
        )
        assertEquals(
            DeadlineHealthBarValidationError.WARNING_NOT_LESS_THAN_MAX_DURATION,
            DeadlineHealthBarPolicy.validate(24, 200, 168)
        )
        assertEquals(
            DeadlineHealthBarValidationError.EXCEEDS_MAX_SUPPORTED_DURATION,
            DeadlineHealthBarPolicy.validate(24, 72, DeadlineHealthBarPolicy.MAX_SUPPORTED_DURATION_HOURS + 1)
        )
    }

    @Test
    fun themePreferenceResolvesSystemAndManualOverridesSafely() {
        assertFalse(AppThemePreference.SYSTEM.resolveDarkTheme(isSystemInDarkTheme = false))
        assertTrue(AppThemePreference.SYSTEM.resolveDarkTheme(isSystemInDarkTheme = true))

        assertFalse(AppThemePreference.LIGHT.resolveDarkTheme(isSystemInDarkTheme = false))
        assertFalse(AppThemePreference.LIGHT.resolveDarkTheme(isSystemInDarkTheme = true))

        assertTrue(AppThemePreference.DARK.resolveDarkTheme(isSystemInDarkTheme = false))
        assertTrue(AppThemePreference.DARK.resolveDarkTheme(isSystemInDarkTheme = true))
    }

    @Test
    fun durationLabelsFormatDaysAndHoursClearly() {
        assertEquals("24시간", DeadlineHealthBarCalculator.formatThresholdHoursLabel(24))
        assertEquals("7일", DeadlineHealthBarCalculator.formatMaxDurationLabel(168))
        assertEquals("14일", DeadlineHealthBarCalculator.formatMaxDurationLabel(336))
        assertEquals("36시간", DeadlineHealthBarCalculator.formatMaxDurationLabel(36))
    }
}
