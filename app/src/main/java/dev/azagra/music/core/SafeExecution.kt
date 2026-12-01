package dev.azagra.music.core

import android.util.Log
import kotlinx.coroutines.CancellationException

/**
 * Centralized safe execution helpers that enforce two strict rules:
 * 1. Never swallow [CancellationException] (preserves structured coroutine cancellation) or JVM [Error]s.
 * 2. Never fail silently — every caught exception is logged via [Log.w] with context.
 */
object SafeExecution {
    @Volatile
    internal var logger: (tag: String, message: String, throwable: Throwable) -> Unit = { tag, message, throwable ->
        try {
            Log.w(tag, message, throwable)
        } catch (_: RuntimeException) {
            // Unmocked android.util.Log in pure JVM unit tests.
        }
    }

    @PublishedApi
    internal fun logWarning(tag: String, operation: String, throwable: Throwable) {
        val detail = throwable.message?.takeIf { it.isNotBlank() } ?: throwable.javaClass.simpleName
        logger(tag, "$operation failed: $detail", throwable)
    }
}

/**
 * Executes [block] returning a [Result], rethrowing [CancellationException] and [Error],
 * and logging any other [Throwable] with [tag] and [operation].
 */
inline fun <T> runSafeCatching(
    tag: String,
    operation: String,
    block: () -> T,
): Result<T> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (err: Error) {
        throw err
    } catch (t: Throwable) {
        SafeExecution.logWarning(tag, operation, t)
        Result.failure(t)
    }
}

/**
 * Executes [block] returning `null` on failure, while rethrowing [CancellationException] / [Error]
 * and logging any other [Throwable].
 */
inline fun <T> runSafeOrNull(
    tag: String,
    operation: String,
    block: () -> T,
): T? = runSafeCatching(tag, operation, block).getOrNull()

/**
 * Executes [block] returning [defaultValue] on failure, while rethrowing [CancellationException] / [Error]
 * and logging any other [Throwable].
 */
inline fun <T> runSafeOrDefault(
    tag: String,
    operation: String,
    defaultValue: T,
    block: () -> T,
): T = runSafeCatching(tag, operation, block).getOrDefault(defaultValue)

/**
 * Executes a side-effect [block] safely, rethrowing [CancellationException] / [Error]
 * and logging any other [Throwable].
 */
inline fun runSafeUnit(
    tag: String,
    operation: String,
    block: () -> Unit,
) {
    runSafeCatching(tag, operation, block)
}
