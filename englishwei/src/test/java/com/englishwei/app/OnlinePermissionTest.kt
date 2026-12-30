package com.englishwei.app

import com.englishwei.app.data.OnlinePermission
import com.englishwei.app.data.ServiceError
import org.junit.Assert.*
import org.junit.Test

class OnlinePermissionTest {
    private val origin = "https://beta.example.org/"
    private val permission = OnlinePermission(origin, null)
    private var saved: String? = null
    private var cancelled = 0
    private fun select(allow: Boolean) = permission.change(allow, { saved = it }, { cancelled++ })

    private fun denied(grant: String?) {
        val problem = runCatching { permission.dispatch(grant) { fail("Unexpected HTTP call") } }.exceptionOrNull()
        assertEquals("LOCAL_ONLY", (problem as? ServiceError)?.code)
    }

    @Test fun defaultsToLocalAndCannotGrantAnUnconfiguredService() {
        denied(null)
        denied("anything")
        val unconfigured = OnlinePermission("", null)
        val problem = runCatching { unconfigured.change(true, { fail() }, { fail() }) }.exceptionOrNull()
        assertEquals("NO_ENDPOINT", (problem as? ServiceError)?.code)
        assertNull(unconfigured.grants.value)
    }

    @Test fun survivesRestartOnlyForTheSamePolicyAndOrigin() {
        select(true)
        assertNotNull(saved)
        assertEquals(saved, OnlinePermission(origin, saved).grants.value)
        assertNull(OnlinePermission(origin, saved!!.replaceFirst("v1|", "v0|")).grants.value)
        assertNull(OnlinePermission(origin, "v1|$origin|invalid").grants.value)
        assertNull(OnlinePermission("https://second.example.org/", saved).grants.value)
    }

    @Test fun closingTwiceCancelsOnceAndReopeningDoesNotReviveOldWork() {
        select(true)
        val first = saved
        select(true)
        assertEquals(first, saved)
        select(false)
        select(false)
        assertNull(saved)
        assertEquals(1, cancelled)
        denied(first)
        select(true)
        denied(first)
        var sent = false
        permission.dispatch(saved) { sent = true }
        assertTrue(sent)
    }

    @Test fun failureToStoreAnOptInNeverOpensNetwork() {
        val failed = runCatching { permission.change(true, { error("No space") }, {}) }
        assertTrue(failed.isFailure)
        assertNull(permission.grants.value)
        denied(null)
    }
}
