package com.englishwei.app.data

import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// An explicit decision is scoped to this policy and endpoint. A new grant has a new ID:
// work already waiting in WorkManager cannot inherit permission from a later decision.
internal class OnlinePermission(private val origin: String, saved: String?) {
    private val prefix = "v1|$origin|"
    private val current = MutableStateFlow(saved?.takeIf {
        val id = it.removePrefix(prefix)
        origin.isNotBlank() && it.startsWith(prefix) &&
            runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)
    })
    val grants = current.asStateFlow()

    fun checkGrant(grant: String?) {
        if (grant == null || grant != current.value) throw ServiceError("LOCAL_ONLY")
    }

    @Synchronized
    fun change(enabled: Boolean, persist: (String?) -> Unit, cancel: () -> Unit) {
        if (enabled == (current.value != null)) return
        if (enabled && origin.isBlank()) throw ServiceError("NO_ENDPOINT")
        val next = if (enabled) prefix + UUID.randomUUID() else null
        persist(next)
        current.value = next
        if (!enabled) cancel()
    }

    // Dispatch and revocation are serialized. No new call can slip past cancelAll().
    @Synchronized
    fun dispatch(grant: String?, enqueue: () -> Unit) {
        checkGrant(grant)
        enqueue()
    }
}
