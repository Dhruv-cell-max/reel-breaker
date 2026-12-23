package com.reelguard.app

import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.reelguard.app.analysis.AnalysisOutcome
import com.reelguard.app.analysis.AnalysisRunner
import com.reelguard.app.analysis.WorkAnalysisScheduler
import com.reelguard.core.tracking.Screen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineAnalysisTest {
    private lateinit var install: TestInstall

    @Before
    fun setUp() {
        install = TestInstall()
        install.completeSetup(minutes = 10)
    }

    @After
    fun tearDown() = install.close()

    private fun enableAnalysis() {
        install.container.settings.update {
            it.copy(analysisEnabled = true, analysisEndpoint = "https://analysis.example.test")
        }
    }

    private fun run() = onMain { install.container.analysisRunner.run() }

    @Test
    fun nothingIsSentUnlessTheUserTurnedItOn() {
        assertEquals(AnalysisOutcome.SKIPPED, run())
        assertTrue(install.transport.sent.isEmpty())
    }

    @Test
    fun onlyHttpsAddressesAreAccepted() {
        assertTrue(AnalysisRunner.isValidEndpoint("https://analysis.example.test/base"))
        assertFalse(AnalysisRunner.isValidEndpoint("http://analysis.example.test"))
        assertFalse(AnalysisRunner.isValidEndpoint("https://user:secret@analysis.example.test"))
        assertFalse(AnalysisRunner.isValidEndpoint(""))
    }

    @Test
    fun beingOfflineKeepsTrackingAndTheLastResult() {
        enableAnalysis()
        assertEquals(AnalysisOutcome.UPDATED, run())
        val saved = install.container.settings.current.analysisJson
        assertNotNull(saved)

        install.transport.online = false
        assertEquals(AnalysisOutcome.RETRY_LATER, run())
        assertEquals(saved, install.container.settings.current.analysisJson)
        assertNotNull(install.container.settings.current.analysisError)

        Tracker(install).watch(Screen.REELS_TAB, 20)
        assertEquals(20_000L, install.usedMillis)

        install.transport.online = true
        assertEquals(AnalysisOutcome.UPDATED, run())
        assertNull(install.container.settings.current.analysisError)
    }

    @Test
    fun anUnreadableAnswerIsDiscarded() {
        enableAnalysis()
        install.transport.response = "<html>captive portal</html>"
        assertEquals(AnalysisOutcome.FAILED, run())
        assertNull(install.container.settings.current.analysisJson)
    }

    @Test
    fun theRequestCarriesNoPersonalText() {
        enableAnalysis()
        Tracker(install).watch(Screen.REELS_TAB, 90)
        run()

        val body = install.transport.sent.single()
        assertTrue(body.contains("\"usedMinutes\":1"))
        listOf("Clear my exam", "Read 5 pages", "2468", "2026").forEach {
            assertFalse("request contains $it", body.contains(it))
        }
    }

    @Test
    fun requestsMadeOfflineWaitForAConnection() {
        val context = testContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )

        WorkAnalysisScheduler(context).requestNow()

        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork("analysis-now").get().single()
        assertEquals(WorkInfo.State.ENQUEUED, work.state)
        assertEquals(NetworkType.CONNECTED, work.constraints.requiredNetworkType)
    }
}
