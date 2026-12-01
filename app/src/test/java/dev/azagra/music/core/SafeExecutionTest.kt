package dev.azagra.music.core

import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SafeExecutionTest {

    private val logged = mutableListOf<Triple<String, String, Throwable>>()
    private lateinit var previousLogger: (String, String, Throwable) -> Unit

    @Before
    fun setUp() {
        previousLogger = SafeExecution.logger
        logged.clear()
        SafeExecution.logger = { tag, message, throwable ->
            logged.add(Triple(tag, message, throwable))
        }
    }

    @After
    fun tearDown() {
        SafeExecution.logger = previousLogger
    }

    @Test
    fun runSafeCatchingReturnsSuccessWithoutLogging() {
        val result = runSafeCatching("TestTag", "compute") { 42 }
        assertTrue(result.isSuccess)
        assertEquals(42, result.getOrNull())
        assertTrue(logged.isEmpty())
    }

    @Test
    fun runSafeCatchingLogsAndReturnsFailureForExceptions() {
        val result = runSafeCatching("TestTag", "parse") {
            throw IllegalStateException("bad input")
        }
        assertTrue(result.isFailure)
        assertEquals(1, logged.size)
        assertEquals("TestTag", logged.first().first)
        assertTrue(logged.first().second.contains("parse failed: bad input"))
    }

    @Test(expected = CancellationException::class)
    fun runSafeCatchingAlwaysRethrowsCancellationException() {
        runSafeCatching("TestTag", "coroTask") {
            throw CancellationException("cancelled")
        }
    }

    @Test(expected = AssertionError::class)
    fun runSafeCatchingAlwaysRethrowsErrors() {
        runSafeCatching("TestTag", "critical") {
            throw AssertionError("fatal error")
        }
    }

    @Test
    fun runSafeOrDefaultAndOrNullFallbackSafely() {
        val fallback = runSafeOrDefault("TestTag", "readInt", -1) {
            throw NumberFormatException("NaN")
        }
        val nullResult = runSafeOrNull<String>("TestTag", "readStr") {
            throw IllegalArgumentException("missing")
        }
        assertEquals(-1, fallback)
        assertNull(nullResult)
        assertEquals(2, logged.size)
    }
}
