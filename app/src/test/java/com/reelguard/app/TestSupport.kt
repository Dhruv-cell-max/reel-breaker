package com.reelguard.app

import android.content.Context
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.reelguard.app.analysis.AnalysisScheduler
import com.reelguard.app.analysis.AnalysisTransport
import com.reelguard.app.data.ClockSource
import com.reelguard.app.data.db.ReelGuardDatabase
import com.reelguard.app.tracking.DeviceActions
import com.reelguard.app.tracking.OverlayPresenter
import com.reelguard.app.tracking.RestrictionModel
import com.reelguard.app.tracking.ScreenSnapshot
import com.reelguard.app.tracking.TrackingController
import com.reelguard.app.tracking.TrackingNotifier
import com.reelguard.app.tracking.WarningModel
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.checkpoint.CheckpointPass
import com.reelguard.core.checkpoint.CheckpointProgress
import com.reelguard.core.checkpoint.CheckpointRules
import com.reelguard.core.checkpoint.CheckpointSettings
import com.reelguard.core.detection.Classification
import com.reelguard.core.detection.Section
import com.reelguard.core.detection.UncertainReason
import com.reelguard.core.security.Pepper
import com.reelguard.core.tracking.Screen
import com.reelguard.core.tracking.WarningLevel
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf

class FakeClock(start: LocalDateTime = LocalDateTime.of(2026, 3, 10, 12, 0)) : ClockSource {
    var now: Long = start.toInstant(ZoneOffset.UTC).toEpochMilli()

    /** Monotonic time, like SystemClock.elapsedRealtime. */
    var elapsed = 1_000_000L

    override fun wallMillis() = now
    override fun zone(): ZoneId = ZoneOffset.UTC

    fun advance(millis: Long) {
        now += millis
        elapsed += millis
    }
}

/** Stands in for the Android Keystore key. */
class TestPepper : Pepper {
    var broken = false

    override fun apply(input: ByteArray): ByteArray {
        check(!broken) { "Keystore unavailable" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("test-only-key".toByteArray(), "HmacSHA256"))
        return mac.doFinal(input)
    }
}

class FakeScheduler : AnalysisScheduler {
    var requests = 0
    var daily: Boolean? = null

    override fun requestNow() {
        requests++
    }

    override fun setDaily(enabled: Boolean) {
        daily = enabled
    }
}

class FakeTransport : AnalysisTransport {
    var online = true
    var response = """{"schemaVersion":1,"observations":[]}"""
    val sent = mutableListOf<String>()

    override suspend fun post(endpoint: String, body: String): String {
        if (!online) throw IOException("No connection")
        sent += body
        return response
    }
}

fun testContext(): Context = ApplicationProvider.getApplicationContext()

/** Run main-looper work until [condition] holds. */
fun pumpUntil(condition: () -> Boolean) {
    repeat(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        if (condition()) return
        Thread.sleep(2)
    }
    throw AssertionError("Timed out waiting")
}

/** Run a suspending call the way the app does: on the main thread. */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> onMain(block: suspend CoroutineScope.() -> T): T {
    val result = CoroutineScope(Dispatchers.Main.immediate).async(block = block)
    pumpUntil { result.isCompleted }
    return result.getCompleted()
}

/** One installation: what is on disk survives [restart], as on a phone. */
class TestInstall(val clock: FakeClock = FakeClock(), beforeFirstStart: (settingsFile: File) -> Unit = {}) {
    private val context = testContext()
    private val id = UUID.randomUUID().toString()
    val settingsFile = File(context.filesDir, "$id.preferences_pb")
    private val databaseName = "$id.db"

    val pepper = TestPepper()
    val scheduler = FakeScheduler()
    val transport = FakeTransport()

    private var storeJob: Job? = null
    private var appScope: CoroutineScope? = null
    private var database: ReelGuardDatabase? = null

    lateinit var container: AppContainer
        private set

    init {
        beforeFirstStart(settingsFile)
        open()
    }

    private fun open() {
        val job = SupervisorJob()
        val dataStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { settingsFile }
        val db = Room.databaseBuilder(context, ReelGuardDatabase::class.java, databaseName).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        storeJob = job
        database = db
        appScope = scope
        container = AppContainer(
            context = context,
            database = db,
            dataStore = dataStore,
            clock = clock,
            pepper = pepper,
            analysisScheduler = scheduler,
            analysisTransport = transport,
            scope = scope,
        )
        container.load()
        pumpUntil { container.loadState.value != LoadState.LOADING }
    }

    fun flush() = onMain { container.flush() }

    /** End the process and start again from what was written to disk. */
    fun restart() {
        flush()
        close()
        open()
    }

    fun close() {
        appScope?.cancel()
        runBlocking { storeJob?.cancelAndJoin() }
        database?.close()
    }

    /** What guided setup stores. */
    fun completeSetup(
        minutes: Int = 10,
        pin: String = "2468",
        timing: IncreaseTiming = IncreaseTiming.NEXT_DAY,
    ) = onMain {
        container.pins.set(pin)
        container.settings.update {
            it.copy(ambition = "Clear my exam", task = "Read 5 pages", taskMinutes = 5, increaseTiming = timing)
        }
        container.allowances.setInitial(minutes)
        container.settings.update { it.copy(setupComplete = true) }
        container.flush()
    }

    val usedMillis: Long get() = container.repository.today.value?.usedMillis ?: 0
}

class FakeOverlay : OverlayPresenter {
    var restriction: RestrictionModel? = null
    var warning: WarningModel? = null
    val warningsShown = mutableListOf<WarningLevel>()

    override val restrictionVisible get() = restriction != null
    override val warningVisible get() = warning != null

    override fun showRestriction(model: RestrictionModel) {
        restriction = model
    }

    override fun dismissRestriction() {
        restriction = null
    }

    override fun showWarning(model: WarningModel) {
        if (warning?.level != model.level) warningsShown += model.level
        warning = model
    }

    override fun dismissWarning() {
        warning = null
    }
}

class FakeActions : DeviceActions {
    var backPresses = 0
    var homeTabPresses = 0
    var homeScreenPresses = 0
    var appOpens = 0
    var homeTabWorks = true

    override fun pressBack(): Boolean {
        backPresses++
        return true
    }

    override fun openInstagramHomeTab(): Boolean {
        homeTabPresses++
        return homeTabWorks
    }

    override fun goToHomeScreen(): Boolean {
        homeScreenPresses++
        return true
    }

    override fun openReelGuard() {
        appOpens++
    }
}

class FakeTrackingNotifier : TrackingNotifier {
    val warnings = mutableListOf<WarningLevel>()
    var detectionProblems = 0

    override fun warning(model: WarningModel) {
        warnings += model.level
    }

    override fun detectionProblem() {
        detectionProblems++
    }

    override fun clearDetectionProblem() = Unit
}

fun snapshot(screen: Screen) = ScreenSnapshot(
    screen,
    when (screen) {
        Screen.REELS_TAB -> Classification.Reels(fromReelsTab = true)
        Screen.REELS_VIEWER -> Classification.Reels(fromReelsTab = false)
        Screen.INSTAGRAM_OTHER -> Classification.NotReels(Section.HOME)
        Screen.INSTAGRAM_UNCERTAIN -> Classification.Uncertain(UncertainReason.SCREEN_NOT_RECOGNIZED)
        Screen.NOT_INSTAGRAM, Screen.SCREEN_OFF -> null
    },
)

/** The accessibility service's brain, fed with screens instead of real Instagram windows. */
class Tracker(private val install: TestInstall) {
    val overlay = FakeOverlay()
    val actions = FakeActions()
    val notifier = FakeTrackingNotifier()
    val controller = install.container.run {
        TrackingController(
            repository = repository,
            settings = settings,
            clock = install.clock,
            elapsedMillis = { install.clock.elapsed },
            overlay = overlay,
            actions = actions,
            // Qualified: inside run {}, a bare "notifier" would be the container's real one.
            notifier = this@Tracker.notifier,
            log = detectionLog,
            instagramVersion = 1,
        )
    }

    /** One snapshot a second, as the service takes while Instagram is in front. */
    fun watch(screen: Screen, seconds: Int) {
        for (second in 0..seconds) {
            controller.onSnapshot(snapshot(screen))
            if (second < seconds) install.clock.advance(1_000)
        }
    }
}

/** A genuine pass: there is deliberately no way to construct one without the checkpoint rules. */
fun checkpointPass(minutes: Int, clock: FakeClock): CheckpointPass = requireNotNull(
    CheckpointRules.tryPass(
        settings = CheckpointSettings(ambition = "Clear my exam", task = "", taskMinutes = 0),
        progress = CheckpointProgress(
            requestedMinutes = minutes,
            pinVerified = true,
            reflection = "A reason that is long enough to be accepted.",
            pauseStartedAtMillis = clock.now - 200_000,
        ),
        pauseSeconds = 15,
        nowMillis = clock.now,
    ),
)
