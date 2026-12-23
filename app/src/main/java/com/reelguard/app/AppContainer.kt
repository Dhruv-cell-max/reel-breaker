package com.reelguard.app

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.reelguard.app.analysis.AnalysisRunner
import com.reelguard.app.analysis.AnalysisScheduler
import com.reelguard.app.analysis.AnalysisTransport
import com.reelguard.app.analysis.HttpsAnalysisTransport
import com.reelguard.app.analysis.WorkAnalysisScheduler
import com.reelguard.app.data.AllowanceController
import com.reelguard.app.data.ClockSource
import com.reelguard.app.data.ConnectivityMonitor
import com.reelguard.app.data.SettingsStore
import com.reelguard.app.data.UsageRepository
import com.reelguard.app.data.WriteQueue
import com.reelguard.app.data.db.ReelGuardDatabase
import com.reelguard.app.notifications.Notifier
import com.reelguard.app.security.PinManager
import com.reelguard.app.tracking.DetectionLog
import com.reelguard.core.security.Pepper
import com.reelguard.core.security.PinHasher
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class LoadState { LOADING, READY, FAILED }

/** Everything the app and the accessibility service share. Built once per process. */
class AppContainer(
    val context: Context,
    database: ReelGuardDatabase,
    dataStore: DataStore<Preferences>,
    val clock: ClockSource,
    pepper: Pepper,
    writeDispatcher: CoroutineDispatcher = Dispatchers.IO,
    hashDispatcher: CoroutineDispatcher = Dispatchers.Default,
    val analysisScheduler: AnalysisScheduler = WorkAnalysisScheduler(context),
    analysisTransport: AnalysisTransport = HttpsAnalysisTransport(),
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val writes = WriteQueue(scope, writeDispatcher)
    val settings = SettingsStore(dataStore, writes)
    val repository = UsageRepository(database.dao(), settings, writes, clock)
    val allowances = AllowanceController(repository, settings, clock)
    val pins = PinManager(settings, PinHasher(pepper), clock, hashDispatcher)
    val notifier = Notifier(context)
    val connectivity = ConnectivityMonitor(context)
    val detectionLog = DetectionLog()
    val analysisRunner = AnalysisRunner(settings, repository, clock, analysisTransport)

    /** True while the accessibility service is actually running. */
    val serviceConnected = MutableStateFlow(false)

    private val _loadState = MutableStateFlow(LoadState.LOADING)
    val loadState: StateFlow<LoadState> = _loadState

    fun load() {
        _loadState.value = LoadState.LOADING
        scope.launch {
            _loadState.value = try {
                settings.load()
                repository.load()
                LoadState.READY
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never fall back to defaults: that could silently drop the user's limit and PIN.
                Log.e("ReelGuard", "Could not load data", e)
                LoadState.FAILED
            }
        }
    }

    suspend fun awaitReady() {
        loadState.first { it == LoadState.READY }
    }

    suspend fun flush() = writes.flush()
}
