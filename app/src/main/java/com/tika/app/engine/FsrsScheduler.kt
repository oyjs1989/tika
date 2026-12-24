package com.tika.app.engine

import com.tika.app.model.CardProgress
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * FSRS-6 调度器，按 open-spaced-repetition 的官方 py-fsrs 实现移植。
 *
 * 和 Scheduler 里的 SM-2 不同：FSRS 为每张卡保存难度（D）、稳定性（S）和
 * 学习阶段（Learning / Review / Relearning）。间隔由「目标记忆率」反推，
 * 所以同样的复习结果，在目标记忆率更高时会安排更短的间隔、更多的复习。
 *
 * 只做纯计算，不依赖 Android；便于单元测试，也便于以后接入参数优化。
 */
object FsrsScheduler {
    const val DAY_MS = 86_400_000L
    const val STABILITY_MIN = 0.001
    const val MAX_INTERVAL_DAYS = 36500
    const val MIN_RETENTION = 0.70
    const val MAX_RETENTION = 0.97

    /** 官方 FSRS-6 默认参数。 */
    val DEFAULT_PARAMETERS: DoubleArray = doubleArrayOf(
        0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194, 0.001, 1.8722,
        0.1666, 0.796, 1.4835, 0.0614, 0.2629, 1.6483, 0.6014, 1.8729, 0.5425,
        0.0912, 0.0658, 0.1542
    )

    /** 与 py-fsrs 默认一致：新卡 1 分钟、10 分钟两步；遗忘后 10 分钟一步。 */
    private val LEARNING_STEPS_MS = longArrayOf(60_000L, 600_000L)
    private val RELEARNING_STEPS_MS = longArrayOf(600_000L)

    private val fuzzRanges: List<FuzzRange> = listOf(
        FuzzRange(2.5, 7.0, 0.15),
        FuzzRange(7.0, 20.0, 0.10),
        FuzzRange(20.0, Double.POSITIVE_INFINITY, 0.05)
    )

    private data class FuzzRange(val start: Double, val end: Double, val factor: Double)

    /** FSRS 内部记忆状态；[fsrsState] 的 0 表示尚未启用 FSRS（会从 SM-2 进度估算）。 */
    private data class CardState(
        val state: FsrsState,
        val step: Int?,
        val stability: Double,
        val difficulty: Double,
        val lastReviewedAt: Long
    )

    private data class CardResult(
        val state: FsrsState,
        val step: Int?,
        val stability: Double,
        val difficulty: Double,
        val dueAt: Long
    )

    /** [fsrsState] 的 wire 值：1 Learning、2 Review、3 Relearning；0 表示未初始化。 */
    enum class FsrsState(val wire: Int) {
        LEARNING(1), REVIEW(2), RELEARNING(3);

        companion object {
            fun fromWire(value: Int): FsrsState? = entries.firstOrNull { it.wire == value }
        }
    }

    /**
     * 计算下一次进度。
     *
     * @param desiredRetention 目标记忆率，例如 0.9；会被限制在 0.70..0.97。
     * @param enableFuzzing 是否对复习卡的间隔做小幅随机分散（Anki/FSRS 的 fuzz）。
     */
    fun schedule(
        previous: CardProgress,
        grade: Grade,
        now: Long,
        desiredRetention: Double,
        enableFuzzing: Boolean = true
    ): CardProgress {
        val retention = desiredRetention.coerceIn(MIN_RETENTION, MAX_RETENTION)
        val rating = grade.ordinal + 1 // Again=1, Hard=2, Good=3, Easy=4
        val initial = stateOf(previous)
        val result = reviewCard(initial, rating, now, retention, enableFuzzing)
        val intervalMs = result.dueAt - now
        val lapsed = initial.state == FsrsState.REVIEW && grade == Grade.AGAIN
        return previous.copy(
            dueAt = result.dueAt,
            intervalDays = intervalMs.toDouble() / DAY_MS.toDouble(),
            ease = previous.ease,
            reps = previous.reps + 1,
            lapses = previous.lapses + if (lapsed) 1 else 0,
            firstReviewedAt = if (previous.lastReviewedAt == 0L) now else previous.firstReviewedAt,
            lastReviewedAt = now,
            fsrsState = result.state.wire,
            fsrsStep = result.step ?: 0,
            stability = result.stability,
            difficulty = result.difficulty
        )
    }

    /**
     * 把旧的 SM-2 进度估算成 FSRS 状态：
     * - 没复习过的新卡：Learning，等第一次评分时初始化 S/D；
     * - 学习步中的卡：Learning；
     * - 已毕业的复习卡：把 SM-2 的间隔当作稳定性 S，ease 粗略映射成难度 D。
     */
    private fun stateOf(previous: CardProgress): CardState {
        val stored = FsrsState.fromWire(previous.fsrsState)
        if (stored != null) {
            return CardState(
                state = stored,
                step = if (stored == FsrsState.REVIEW) null else previous.fsrsStep,
                stability = previous.stability,
                difficulty = previous.difficulty,
                lastReviewedAt = previous.lastReviewedAt
            )
        }
        if (previous.lastReviewedAt == 0L) {
            return CardState(FsrsState.LEARNING, 0, 0.0, 0.0, 0L)
        }
        if (previous.intervalDays < 1.0) {
            return CardState(FsrsState.LEARNING, 0, 0.0, 0.0, previous.lastReviewedAt)
        }
        return CardState(
            state = FsrsState.REVIEW,
            step = null,
            stability = previous.intervalDays.coerceAtLeast(STABILITY_MIN),
            difficulty = (2.5 + (2.5 - previous.ease) * 3.0).coerceIn(1.0, 10.0),
            lastReviewedAt = previous.lastReviewedAt
        )
    }

    private fun reviewCard(
        initial: CardState,
        rating: Int,
        now: Long,
        retention: Double,
        enableFuzzing: Boolean
    ): CardResult {
        var state = initial.state
        var step = initial.step
        var stability = initial.stability
        var difficulty = initial.difficulty
        val daysSince = if (initial.lastReviewedAt == 0L) {
            null
        } else {
            ((now - initial.lastReviewedAt).coerceAtLeast(0L) / DAY_MS).toInt()
        }
        var intervalMs = 0L

        when (initial.state) {
            FsrsState.LEARNING, FsrsState.RELEARNING -> {
                val steps = if (initial.state == FsrsState.LEARNING) {
                    LEARNING_STEPS_MS
                } else {
                    RELEARNING_STEPS_MS
                }
                // 第一次评分、或跨天后再次复习，用公式更新 S/D；当天的后续复习用短期稳定性。
                if (stability == 0.0 || difficulty == 0.0) {
                    stability = initialStability(rating)
                    difficulty = initialDifficulty(rating, clamp = true)
                } else if (daysSince != null && daysSince < 1) {
                    stability = shortTermStability(stability, rating)
                    difficulty = nextDifficulty(difficulty, rating)
                } else {
                    stability = nextStability(difficulty, stability, retrievability(now, initial.lastReviewedAt, stability), rating)
                    difficulty = nextDifficulty(difficulty, rating)
                }
                step = step ?: 0

                // 当前设定的学习步比卡片记录的少，按毕业处理。
                if (steps.isEmpty() || (step >= steps.size && rating >= 2)) {
                    state = FsrsState.REVIEW
                    step = null
                    intervalMs = nextIntervalDays(stability, retention) * DAY_MS
                } else {
                    when (rating) {
                        1 -> { // Again
                            step = 0
                            intervalMs = steps[0]
                        }
                        2 -> { // Hard
                            step = if (step >= steps.size) steps.size - 1 else step
                            intervalMs = if (step == 0 && steps.size == 1) {
                                steps[0] * 3 / 2
                            } else if (step == 0 && steps.size >= 2) {
                                (steps[0] + steps[1]) / 2
                            } else {
                                steps[step]
                            }
                        }
                        3 -> { // Good
                            if (step + 1 == steps.size) {
                                state = FsrsState.REVIEW
                                step = null
                                intervalMs = nextIntervalDays(stability, retention) * DAY_MS
                            } else {
                                step += 1
                                intervalMs = steps[step]
                            }
                        }
                        else -> { // Easy
                            state = FsrsState.REVIEW
                            step = null
                            intervalMs = nextIntervalDays(stability, retention) * DAY_MS
                        }
                    }
                }
            }

            FsrsState.REVIEW -> {
                if (daysSince != null && daysSince < 1) {
                    stability = shortTermStability(stability, rating)
                } else {
                    stability = nextStability(difficulty, stability, retrievability(now, initial.lastReviewedAt, stability), rating)
                }
                difficulty = nextDifficulty(difficulty, rating)
                when (rating) {
                    1 -> { // Again
                        if (RELEARNING_STEPS_MS.isEmpty()) {
                            intervalMs = nextIntervalDays(stability, retention) * DAY_MS
                        } else {
                            state = FsrsState.RELEARNING
                            step = 0
                            intervalMs = RELEARNING_STEPS_MS[0]
                        }
                    }
                    else -> {
                        intervalMs = nextIntervalDays(stability, retention) * DAY_MS
                    }
                }
            }
        }

        var dueAt = now + intervalMs
        if (enableFuzzing && state == FsrsState.REVIEW) {
            val fuzzedDays = fuzzedIntervalDays((intervalMs / DAY_MS).toInt())
            dueAt = now + fuzzedDays * DAY_MS
        }
        return CardResult(state, step, stability, difficulty, dueAt)
    }

    private fun retrievability(now: Long, lastReviewedAt: Long, stability: Double): Double {
        if (lastReviewedAt == 0L || stability <= 0.0) return 0.0
        val elapsedDays = ((now - lastReviewedAt).coerceAtLeast(0L) / DAY_MS).toDouble()
        val decay = -DEFAULT_PARAMETERS[20]
        val factor = 0.9.pow(1.0 / decay) - 1.0
        return (1.0 + factor * elapsedDays / stability).pow(decay)
    }

    private fun initialStability(rating: Int): Double =
        DEFAULT_PARAMETERS[rating - 1].coerceAtLeast(STABILITY_MIN)

    private fun initialDifficulty(rating: Int, clamp: Boolean): Double {
        val raw = DEFAULT_PARAMETERS[4] - exp(DEFAULT_PARAMETERS[5] * (rating - 1)) + 1.0
        return if (clamp) raw.coerceIn(1.0, 10.0) else raw
    }

    private fun nextDifficulty(difficulty: Double, rating: Int): Double {
        val delta = -(DEFAULT_PARAMETERS[6] * (rating - 3))
        val damped = (10.0 - difficulty) * delta / 9.0
        val next = difficulty + damped
        val meanReverted = DEFAULT_PARAMETERS[7] * initialDifficulty(4, clamp = false) +
            (1.0 - DEFAULT_PARAMETERS[7]) * next
        return meanReverted.coerceIn(1.0, 10.0)
    }

    private fun shortTermStability(stability: Double, rating: Int): Double {
        var increase = exp(DEFAULT_PARAMETERS[17] * (rating - 3 + DEFAULT_PARAMETERS[18])) *
            stability.pow(-DEFAULT_PARAMETERS[19])
        if (rating >= 2) increase = max(increase, 1.0)
        return (stability * increase).coerceAtLeast(STABILITY_MIN)
    }

    private fun nextStability(
        difficulty: Double,
        stability: Double,
        retrievability: Double,
        rating: Int
    ): Double {
        val next = if (rating == 1) {
            val longTerm = DEFAULT_PARAMETERS[11] *
                difficulty.pow(-DEFAULT_PARAMETERS[12]) *
                ((stability + 1.0).pow(DEFAULT_PARAMETERS[13]) - 1.0) *
                exp((1.0 - retrievability) * DEFAULT_PARAMETERS[14])
            val shortTermCap = stability / exp(DEFAULT_PARAMETERS[17] * DEFAULT_PARAMETERS[18])
            min(longTerm, shortTermCap)
        } else {
            val hardPenalty = if (rating == 2) DEFAULT_PARAMETERS[15] else 1.0
            val easyBonus = if (rating == 4) DEFAULT_PARAMETERS[16] else 1.0
            stability * (
                1.0 +
                    exp(DEFAULT_PARAMETERS[8]) *
                    (11.0 - difficulty) *
                    stability.pow(-DEFAULT_PARAMETERS[9]) *
                    (exp((1.0 - retrievability) * DEFAULT_PARAMETERS[10]) - 1.0) *
                    hardPenalty *
                    easyBonus
                )
        }
        return next.coerceAtLeast(STABILITY_MIN)
    }

    private fun nextIntervalDays(stability: Double, retention: Double): Long {
        val decay = -DEFAULT_PARAMETERS[20]
        val factor = 0.9.pow(1.0 / decay) - 1.0
        val raw = stability / factor * (retention.pow(1.0 / decay) - 1.0)
        return raw.roundToInt().coerceIn(1, MAX_INTERVAL_DAYS).toLong()
    }

    private fun fuzzedIntervalDays(intervalDays: Int): Int {
        if (intervalDays < 2.5) return intervalDays
        var delta = 1.0
        fuzzRanges.forEach { range ->
            delta += range.factor * max(
                min(intervalDays.toDouble(), range.end) - range.start,
                0.0
            )
        }
        var minIvl = (intervalDays - delta).roundToInt()
        var maxIvl = (intervalDays + delta).roundToInt()
        minIvl = max(2, minIvl)
        maxIvl = min(maxIvl, MAX_INTERVAL_DAYS)
        minIvl = min(minIvl, maxIvl)
        val fuzzed = floor(Random.Default.nextDouble() * (maxIvl - minIvl + 1) + minIvl).toInt()
        return fuzzed.coerceAtMost(MAX_INTERVAL_DAYS)
    }
}
