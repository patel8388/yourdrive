package com.shreeji.yourdrive.ai

import com.shreeji.yourdrive.core.Policy
import com.shreeji.yourdrive.core.TaskBudget
import kotlinx.coroutines.CancellationException

class Router(private val gemma: GemmaEngine, private val cloud: CloudClient) {
    suspend fun complete(mode: Policy.Mode, cloudConsent: Boolean, settings: CloudSettings,
                         system: String, prompt: String, budget: TaskBudget): Answer {
        if (mode != Policy.Mode.CLOUD) {
            check(budget.reserveCall()) { "Task call limit reached or stopped." }
            try { return gemma.complete(system,prompt) }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { if(mode == Policy.Mode.LOCAL || !Policy.canSendToCloud(mode,cloudConsent)) throw e }
        }
        check(Policy.canSendToCloud(mode,cloudConsent)) { "Cloud processing has not been authorized for this task." }
        check(budget.reserveCall()) { "Task call limit reached or stopped." }
        return cloud.complete(settings,system,prompt)
    }
}
