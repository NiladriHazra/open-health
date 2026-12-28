package dev.watchtracker.ui.food

import dev.watchtracker.data.cloud.CloudException
import dev.watchtracker.data.connectors.ConnectedAccount
import dev.watchtracker.ui.connectors.sameDexcomLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseConnectionTest {
    private val account = ConnectedAccount("example", "dexcom", "ACTIVE")

    @Test fun onlyOfferSignInWhenSettingsCanActuallyStartIt() {
        assertEquals(DexcomStage.LOCAL_ONLY, dexcomEntry(signedIn = false, canSignIn = false))
        assertEquals(DexcomStage.SIGNED_OUT, dexcomEntry(signedIn = false, canSignIn = true))
        assertEquals(DexcomStage.CHECK, dexcomEntry(signedIn = true, canSignIn = true))
    }

    @Test fun hostedPreviewRequiresOneActiveDexcomAccount() {
        val other = account.copy(toolkitSlug = "strava")
        assertEquals(DexcomStage.READY, dexcomStage(listOf(other), null))
        assertEquals(DexcomStage.WAITING, dexcomStage(listOf(account.copy(status = "INITIATED")), null))
        assertEquals(DexcomStage.EXPIRED, dexcomStage(listOf(account.copy(status = "EXPIRED")), null))
        assertEquals(DexcomStage.MANAGE, dexcomStage(listOf(account, account.copy(id = "second")), null))
        assertEquals(DexcomStage.CONNECTED, dexcomStage(listOf(other, account), null))
    }

    @Test fun onlyKnownSetupErrorsIndicateThatOpenHealthHasNotEnabledLinking() {
        assertTrue(dexcomSetupUnavailable(CloudException(422, "connector_setup_required", "")))
        assertTrue(dexcomSetupUnavailable(CloudException(503, "connectors_unavailable", "")))
        assertFalse(dexcomSetupUnavailable(CloudException(503, "service_unavailable", "")))
        assertFalse(dexcomSetupUnavailable(CloudException(409, "connection_inactive", "")))
        assertFalse(dexcomSetupUnavailable(java.io.IOException("network")))
    }

    @Test fun returningFromBrowserDoesNotConfirmTheWrongAccount() {
        assertEquals(DexcomStage.MISSING, dexcomStage(emptyList(), "example"))
        assertEquals(DexcomStage.WAITING, dexcomStage(listOf(account.copy(status = "INITIALIZING")), "example"))
        assertEquals(DexcomStage.MANAGE, dexcomStage(listOf(account), "different"))
        assertEquals(DexcomStage.CONNECTED, dexcomStage(listOf(account), "example"))
    }

    @Test fun staleAndDisabledLinksNeverOfferAnotherBrowserRequest() {
        val statuses = mapOf(
            "EXPIRED" to DexcomStage.EXPIRED,
            "disabled" to DexcomStage.DISABLED,
            "FAILED" to DexcomStage.FAILED,
            "REVOKED" to DexcomStage.FAILED,
            "INACTIVE" to DexcomStage.FAILED,
            "unrecognized" to DexcomStage.MANAGE,
        )
        statuses.forEach { (status, expected) ->
            val rows = listOf(account.copy(status = status))
            assertEquals(expected, dexcomStage(rows, null))
            assertEquals(expected, dexcomStage(rows, account.id))
            assertEquals(DexcomStage.MANAGE, dexcomStage(rows, "different"))
        }
    }

    @Test fun anotherPendingOrExpiredLinkCannotBeSilentlyIgnored() {
        val pending = account.copy(id = "second", status = "INITIATED")
        val expired = pending.copy(status = "EXPIRED")
        assertEquals(DexcomStage.MANAGE, dexcomStage(listOf(account, pending), account.id))
        assertEquals(DexcomStage.MANAGE, dexcomStage(listOf(expired, account), null))
        assertEquals(DexcomStage.MANAGE, dexcomStage(listOf(pending, pending.copy(id = "third")), null))
        assertEquals(DexcomStage.MANAGE, dexcomStage(listOf(account.copy(id = "")), null))
    }

    @Test fun confirmationCoversOnlyTheReviewedDexcomLinksAndStatuses() {
        val pending = account.copy(id = "second", status = "INITIATED")
        val reviewed = listOf(account, pending)
        assertTrue(sameDexcomLinks(reviewed, reviewed.reversed()))
        assertFalse(sameDexcomLinks(reviewed, listOf(account)))
        assertFalse(sameDexcomLinks(reviewed, reviewed + account.copy(id = "new")))
        assertFalse(sameDexcomLinks(reviewed, listOf(account.copy(id = "replacement"), pending)))
        assertFalse(sameDexcomLinks(reviewed, listOf(account, pending.copy(status = "ACTIVE"))))
        assertFalse(sameDexcomLinks(listOf(account, account), listOf(account, account)))
    }

    private val withReading = GlucoseConnection(allowed = true, latest = "12:00 PM", refreshing = false, failed = false)

    @Test fun permissionOffTakesPriorityOverCachedReadingsAndRefreshState() {
        val revoked = withReading.copy(allowed = false, refreshing = true, failed = true)
        assertEquals("Read access is off", revoked.status)
        assertEquals("Access declined", revoked.copy(declined = true).status)
    }

    @Test fun readPermissionDoesNotImplyAConnectedDevice() {
        assertEquals("No readings imported", withReading.copy(latest = null).status)
        assertEquals("Last reading · 12:00 PM", withReading.status)
    }

    @Test fun refreshAndErrorsTakePriorityOverStaleTimestamp() {
        val failed = withReading.copy(failed = true)
        assertEquals("Sync incomplete", failed.status)
        assertEquals("Checking readings…", failed.copy(refreshing = true).status)
    }
}
