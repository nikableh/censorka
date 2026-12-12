package moe.nikableh.censorka.data.crash

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeCrashReportRepository(
    initial: CrashReport? = null,
) : CrashReportRepository {
    val report = MutableStateFlow(initial)
    var failDismiss = false

    override val latest: Flow<CrashReport?> = report

    override suspend fun dismiss(): Boolean {
        if (failDismiss) return false
        report.value = null
        return true
    }
}
