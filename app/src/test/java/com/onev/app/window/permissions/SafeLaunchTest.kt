package com.onev.app.window.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeLaunchTest {

    @Test
    fun opensPrimaryWhenResolvableAndSucceeds() {
        val started = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val index = SafeLaunch.openFirstAvailable(
            candidates = listOf("overlay", "appDetails", "home"),
            canResolve = { true },
            start = { started += it },
            onFailure = { intent, _ -> failures += intent },
        )
        assertEquals(0, index)
        assertEquals(listOf("overlay"), started)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun fallsBackWhenPrimaryStartThrows() {
        val started = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val index = SafeLaunch.openFirstAvailable(
            candidates = listOf("overlay", "appDetails", "home"),
            canResolve = { true },
            start = {
                if (it == "overlay") throw RuntimeException("activity not found")
                started += it
            },
            onFailure = { intent, _ -> failures += intent },
        )
        assertEquals(1, index)
        assertEquals(listOf("appDetails"), started)
        assertEquals(listOf("overlay"), failures)
    }

    @Test
    fun fallsBackWhenPrimaryNotResolvable() {
        val started = mutableListOf<String>()
        val index = SafeLaunch.openFirstAvailable(
            candidates = listOf("devOptions", "appDetails", "home"),
            canResolve = { it != "devOptions" },
            start = { started += it },
        )
        assertEquals(1, index)
        assertEquals(listOf("appDetails"), started)
    }

    @Test
    fun resolveFailureIsContainedAndTriesFallback() {
        val started = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val index = SafeLaunch.openFirstAvailable(
            candidates = listOf("primary", "fallback"),
            canResolve = { if (it == "primary") throw IllegalStateException("boom") else true },
            start = { started += it },
            onFailure = { candidate, _ -> errors += candidate },
        )
        assertEquals(1, index)
        assertEquals(listOf("fallback"), started)
        assertEquals(listOf("primary"), errors)
    }

    @Test
    fun unresolvableCandidatesAreStillAttemptedSafelyForOemVisibility() {
        val started = mutableListOf<String>()
        val index = SafeLaunch.openFirstAvailable(
            candidates = listOf("hiddenOemSettings", "fallback"),
            canResolve = { false },
            start = { started += it },
        )
        assertEquals(0, index)
        assertEquals(listOf("hiddenOemSettings"), started)
    }

    @Test
    fun returnsMinusOneAfterAllCandidatesFailWithoutThrowing() {
        val failures = mutableListOf<String>()
        val index = SafeLaunch.openFirstAvailable(
            candidates = listOf("a", "b", "c"),
            canResolve = { true },
            start = { throw SecurityException("denied") },
            onFailure = { candidate, _ -> failures += candidate },
        )
        assertEquals(-1, index)
        // Primary phase tries each resolvable candidate once; no duplicate retry.
        assertEquals(listOf("a", "b", "c"), failures)
    }

    @Test
    fun handlesEmptyCandidateList() {
        val index = SafeLaunch.openFirstAvailable(
            candidates = emptyList<String>(),
            canResolve = { true },
            start = {},
        )
        assertEquals(-1, index)
    }
}
