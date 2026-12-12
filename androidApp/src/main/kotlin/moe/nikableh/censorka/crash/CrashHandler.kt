package moe.nikableh.censorka.crash

/**
 * Writes a report for an uncaught exception, then hands the exception on to the handler that was there before,
 * which is the one that ends the process.
 */
class CrashHandler(
    private val previous: Thread.UncaughtExceptionHandler?,
    private val write: (Thread, Throwable) -> Unit,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        error: Throwable,
    ) {
        try {
            write(thread, error)
        } catch (failure: Throwable) {
            // Anything thrown here would replace the crash being reported, and the process ends either way
        } finally {
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        fun install(write: (Thread, Throwable) -> Unit) {
            Thread.setDefaultUncaughtExceptionHandler(CrashHandler(Thread.getDefaultUncaughtExceptionHandler(), write))
        }
    }
}
