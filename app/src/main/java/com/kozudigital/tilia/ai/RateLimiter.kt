package com.kozudigital.tilia.ai

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Token-bucket rate limiter for outbound OpenRouter requests.
 *
 * - Request-level: refills [capacityPerMin] tokens per minute, one bucket token
 *   per acquire. Default 30 req/min.
 * - Model-tokens accounting: [recordTokens] tallies `usage.total_tokens` so
 *   callers can surface cost/throughput dashboards.
 *
 * Thread-safe: all mutations happen under a single [Mutex].
 */
@Singleton
class RateLimiter @Inject constructor() {
    private val capacityPerMin: Int = DEFAULT_CAPACITY_PER_MIN
    private val clock: () -> Long = { System.currentTimeMillis() }
    private val mutex = Mutex()
    private var tokens: Double = capacityPerMin.toDouble()
    private var lastRefill: Long = clock()
    private val tokensUsed = AtomicLong(0)
    private val requestsMade = AtomicLong(0)

    /** Refill rate: tokens per millisecond. */
    private val refillPerMs: Double
        get() = capacityPerMin.toDouble() / 60_000.0

    /**
     * Suspends until one bucket token is available, then consumes it.
     */
    suspend fun acquire() {
        while (true) {
            val waitMs = mutex.withLock {
                refillLocked()
                if (tokens >= 1.0) {
                    tokens -= 1.0
                    requestsMade.incrementAndGet()
                    return
                }
                // Time until next whole token.
                val deficit = 1.0 - tokens
                max(1L, (deficit / refillPerMs).toLong())
            }
            delay(min(waitMs, 60_000L))
        }
    }

    fun recordTokens(total: Int) {
        if (total > 0) tokensUsed.addAndGet(total.toLong())
    }

    fun snapshot(): Snapshot = Snapshot(
        requestsMade = requestsMade.get(),
        tokensUsed = tokensUsed.get(),
        availableBucket = tokens.coerceAtLeast(0.0),
        capacityPerMin = capacityPerMin,
    )

    private fun refillLocked() {
        val now = clock()
        val elapsed = now - lastRefill
        if (elapsed <= 0) return
        tokens = min(
            capacityPerMin.toDouble(),
            tokens + elapsed * refillPerMs,
        )
        lastRefill = now
    }

    data class Snapshot(
        val requestsMade: Long,
        val tokensUsed: Long,
        val availableBucket: Double,
        val capacityPerMin: Int,
    )

    companion object {
        const val DEFAULT_CAPACITY_PER_MIN = 30
    }
}
