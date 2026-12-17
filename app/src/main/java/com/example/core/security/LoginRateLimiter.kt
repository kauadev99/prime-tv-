package com.example.core.security

import java.util.concurrent.ConcurrentHashMap

class LoginRateLimiter(
    private val maxAttemptsBeforeLock: Int = 5,
    private val baseCooldownMs: Long = 30_000L,
) {
    private data class AttemptWindow(
        val failureCount: Int = 0,
        val lockedUntilMs: Long = 0L,
    )

    private val attempts = ConcurrentHashMap<String, AttemptWindow>()

    fun remainingCooldownSeconds(partnerCode: String, nowMs: Long = System.currentTimeMillis()): Int {
        val window = attempts[partnerCode] ?: return 0
        if (window.lockedUntilMs <= nowMs) return 0
        return (((window.lockedUntilMs - nowMs) + 999L) / 1000L).toInt()
    }

    fun recordFailure(partnerCode: String, nowMs: Long = System.currentTimeMillis()): Int {
        val prev = attempts[partnerCode] ?: AttemptWindow()
        val nextCount = prev.failureCount + 1
        val lockUntil = if (nextCount >= maxAttemptsBeforeLock) {
            val multiplier = (nextCount - maxAttemptsBeforeLock + 1).coerceAtMost(6)
            nowMs + baseCooldownMs * multiplier
        } else {
            0L
        }
        attempts[partnerCode] = AttemptWindow(nextCount, lockUntil)
        return if (lockUntil > nowMs) (((lockUntil - nowMs) + 999L) / 1000L).toInt() else 0
    }

    fun recordSuccess(partnerCode: String) {
        attempts.remove(partnerCode)
    }
}
