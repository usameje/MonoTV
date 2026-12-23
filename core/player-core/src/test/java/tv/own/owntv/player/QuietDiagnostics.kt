package tv.own.owntv.player

/**
 * Diagnostics whose log reader has already given up. A JVM has no `logcat`, and the reader's waits between
 * restarts go through SystemClock, where Robolectric moves the shared test clock instead of waiting: the
 * engine's timeouts would then run out by themselves in the middle of a test.
 */
internal fun quietDiagnostics() = PlayerDiagnostics().apply {
    start()
    Thread.getAllStackTraces().keys.filter { it.name == "owntv-logcat" }.forEach { it.join(30_000) }
}
