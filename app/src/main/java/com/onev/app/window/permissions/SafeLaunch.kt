package com.onev.app.window.permissions

/**
 * Pure fallback planner for launching external settings screens. Kept free of
 * Android imports so the decision and error-handling behaviour is unit-testable
 * on the JVM.
 */
object SafeLaunch {

    /**
     * Tries each candidate in order. A candidate that reports as resolvable is
     * started first; if no resolvable candidate succeeds, every candidate is
     * still attempted safely because some OEMs hide settings activities from
     * `resolveActivity` (package visibility). Any exception thrown by
     * [canResolve] or [start] is contained and reported via [onFailure].
     *
     * @return index of the candidate that started, or -1 when all failed.
     */
    fun <T> openFirstAvailable(
        candidates: List<T>,
        canResolve: (T) -> Boolean,
        start: (T) -> Unit,
        onFailure: (T, Exception) -> Unit = { _, _ -> },
    ): Int {
        if (candidates.isEmpty()) return -1
        val attempted = BooleanArray(candidates.size)
        for ((index, candidate) in candidates.withIndex()) {
            val resolvable = try {
                canResolve(candidate)
            } catch (e: Exception) {
                onFailure(candidate, e)
                false
            }
            if (!resolvable) continue
            attempted[index] = true
            try {
                start(candidate)
                return index
            } catch (e: Exception) {
                onFailure(candidate, e)
            }
        }
        for ((index, candidate) in candidates.withIndex()) {
            if (attempted[index]) continue
            try {
                start(candidate)
                return index
            } catch (e: Exception) {
                onFailure(candidate, e)
            }
        }
        return -1
    }
}
