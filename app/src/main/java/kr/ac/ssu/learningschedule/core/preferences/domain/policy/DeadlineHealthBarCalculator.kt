package kr.ac.ssu.learningschedule.core.preferences.domain.policy

import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy

/**
 * 마감까지 남은 시간 기반 시각적 긴급도 분류.
 *
 * 제출 완료·미제출 여부를 추정하지 않으며,
 * [NO_DEADLINE]과 [PAST_DUE]는 유효한 예정 마감과 명확히 구별한다.
 */
enum class DeadlineHealthStatus {
    NO_DEADLINE,
    PAST_DUE,
    URGENT,
    WARNING,
    SAFE
}

data class DeadlineHealthEvaluation(
    val status: DeadlineHealthStatus,
    val remainingDuration: Duration?,
    val remainingRatio: Float?,
    val policy: DeadlineHealthBarPolicy
) {
    val remainingPercentRounded: Int?
        get() = remainingRatio?.let { (it * 100f).roundToInt() }

    val shouldRenderBar: Boolean
        get() = status != DeadlineHealthStatus.NO_DEADLINE && remainingRatio != null
}

object DeadlineHealthBarCalculator {

    fun evaluate(
        dueAt: Instant?,
        now: Instant,
        policy: DeadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT
    ): DeadlineHealthEvaluation {
        if (dueAt == null) {
            return DeadlineHealthEvaluation(
                status = DeadlineHealthStatus.NO_DEADLINE,
                remainingDuration = null,
                remainingRatio = null,
                policy = policy
            )
        }
        return evaluateRemaining(
            remaining = Duration.between(now, dueAt),
            policy = policy
        )
    }

    fun evaluateRemaining(
        remaining: Duration,
        policy: DeadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT
    ): DeadlineHealthEvaluation {
        if (remaining.isNegative) {
            return DeadlineHealthEvaluation(
                status = DeadlineHealthStatus.PAST_DUE,
                remainingDuration = remaining,
                remainingRatio = 0f,
                policy = policy
            )
        }

        val urgentDuration = Duration.ofHours(policy.urgentThresholdHours.toLong())
        val warningDuration = Duration.ofHours(policy.warningThresholdHours.toLong())
        val maxDurationSeconds = policy.maxDurationHours.toDouble() * 3600.0
        val remainingSeconds = remaining.seconds.toDouble() + (remaining.nano.toDouble() / 1_000_000_000.0)
        val ratio = (remainingSeconds / maxDurationSeconds).toFloat().coerceIn(0f, 1f)

        val status = when {
            remaining <= urgentDuration -> DeadlineHealthStatus.URGENT
            remaining <= warningDuration -> DeadlineHealthStatus.WARNING
            else -> DeadlineHealthStatus.SAFE
        }

        return DeadlineHealthEvaluation(
            status = status,
            remainingDuration = remaining,
            remainingRatio = ratio,
            policy = policy
        )
    }

    fun formatThresholdHoursLabel(hours: Int): String = "${hours}시간"

    fun formatMaxDurationLabel(hours: Int): String {
        return if (hours >= 24 && hours % 24 == 0) {
            "${hours / 24}일"
        } else {
            "${hours}시간"
        }
    }
}
