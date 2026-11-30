package com.delegation.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class DiagnosticsStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        DiagnosticsStore.clear(context)
    }

    @Test
    fun resume_logsHistory_whenScopesChange() {
        val logged =
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_RESUME,
                listOf("CERT_INSTALL", "SECURITY_LOGS"),
            )
        assertTrue(logged)
        val history = DiagnosticsStore.history(context)
        assertEquals(1, history.size)
        assertEquals(DiagnosticsStore.SOURCE_RESUME, history[0].source)
        assertEquals(listOf("CERT_INSTALL", "SECURITY_LOGS"), history[0].scopesAfter)
        assertEquals(listOf("CERT_INSTALL", "SECURITY_LOGS"), history[0].added)
        assertTrue(history[0].removed.isEmpty())
    }

    @Test
    fun resume_doesNotLog_whenScopesUnchanged() {
        DiagnosticsStore.recordObservation(
            context,
            DiagnosticsStore.SOURCE_RESUME,
            listOf("CERT_INSTALL"),
        )
        val logged =
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_RESUME,
                listOf("CERT_INSTALL"),
            )
        assertFalse(logged)
        assertEquals(1, DiagnosticsStore.history(context).size)
    }

    @Test
    fun broadcastEmptyFlash_ignoredWhenRecentNonEmpty() {
        assertTrue(
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_BROADCAST,
                listOf("CERT_INSTALL", "NETWORK_ACTIVITY_LOGS"),
            ),
        )
        val ignored =
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_BROADCAST,
                emptyList(),
            )
        assertFalse(ignored)
        val history = DiagnosticsStore.history(context)
        assertEquals(1, history.size)
        assertEquals(
            listOf("CERT_INSTALL", "NETWORK_ACTIVITY_LOGS"),
            history[0].scopesAfter,
        )
    }

    @Test
    fun broadcastThenFinalScopes_singleCoalescedRow() {
        assertTrue(
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_RESUME,
                listOf("CERT_INSTALL"),
            ),
        )
        assertTrue(
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_BROADCAST,
                emptyList(),
            ),
        )
        assertTrue(
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_BROADCAST,
                listOf("BLOCK_UNINSTALL", "ENABLE_SYSTEM_APP", "SECURITY_LOGS"),
            ),
        )

        val broadcasts =
            DiagnosticsStore.history(context)
                .filter { it.source == DiagnosticsStore.SOURCE_BROADCAST }
        assertEquals("Expected one coalesced broadcast row: $broadcasts", 1, broadcasts.size)
        assertEquals(
            listOf("BLOCK_UNINSTALL", "ENABLE_SYSTEM_APP", "SECURITY_LOGS"),
            broadcasts[0].scopesAfter,
        )
        assertTrue(broadcasts[0].added.contains("BLOCK_UNINSTALL"))
    }

    @Test
    fun manualRefresh_logsWhenScopesChange() {
        DiagnosticsStore.recordObservation(
            context,
            DiagnosticsStore.SOURCE_RESUME,
            listOf("CERT_INSTALL"),
        )
        val logged =
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_MANUAL,
                listOf("CERT_INSTALL", "PACKAGE_ACCESS"),
            )
        assertTrue(logged)
        val latest = DiagnosticsStore.history(context).first()
        assertEquals(DiagnosticsStore.SOURCE_MANUAL, latest.source)
        assertEquals(listOf("PACKAGE_ACCESS"), latest.added)
    }

    @Test
    fun securityLogging_notDelegated_whenScopeMissing() {
        // Robolectric DPM typically has no SECURITY_LOGS delegation → Not delegated (not Unknown).
        val status = DiagnosticsStore.securityLoggingStatus(context)
        assertEquals(DiagnosticsStore.LoggingStatus.NOT_DELEGATED, status)
    }

    @Test
    fun rapidBroadcasts_mergeToSingleHistoryRow() {
        assertTrue(
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_BROADCAST,
                listOf("A"),
            ),
        )
        assertTrue(
            DiagnosticsStore.recordObservation(
                context,
                DiagnosticsStore.SOURCE_BROADCAST,
                listOf("A", "B"),
            ),
        )
        assertEquals(1, DiagnosticsStore.history(context).size)
        assertEquals(listOf("A", "B"), DiagnosticsStore.history(context)[0].scopesAfter)
    }
}
