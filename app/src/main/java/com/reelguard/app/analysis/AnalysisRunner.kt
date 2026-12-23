package com.reelguard.app.analysis

import com.reelguard.app.data.ClockSource
import com.reelguard.app.data.SettingsStore
import com.reelguard.app.data.UsageRepository
import com.reelguard.core.analysis.AnalysisPayload
import com.reelguard.core.analysis.AnalysisResponse
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun interface AnalysisTransport {
    /** POST [body] to the service at [endpoint] and return the response body. */
    suspend fun post(endpoint: String, body: String): String
}

private const val MAX_RESPONSE_BYTES = 64 * 1024

class HttpsAnalysisTransport : AnalysisTransport {
    override suspend fun post(endpoint: String, body: String): String = withContext(Dispatchers.IO) {
        val url = URI.create(endpoint.trimEnd('/') + "/v1/analyze").toURL()
        val connection = url.openConnection() as? HttpsURLConnection ?: throw IOException("HTTPS is required")
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            connection.outputStream.use { it.write(body.toByteArray()) }
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("The service answered with HTTP $code")
            connection.inputStream.use { readCapped(it) }
        } finally {
            connection.disconnect()
        }
    }

    private fun readCapped(input: InputStream): String {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            buffer.write(chunk, 0, read)
            if (buffer.size() > MAX_RESPONSE_BYTES) throw IOException("The response is too large")
        }
        return buffer.toString("UTF-8")
    }
}

enum class AnalysisOutcome { UPDATED, SKIPPED, RETRY_LATER, FAILED }

/** Sends the aggregated daily totals and stores the answer. Runs on the main thread. */
class AnalysisRunner(
    private val settings: SettingsStore,
    private val repository: UsageRepository,
    private val clock: ClockSource,
    private val transport: AnalysisTransport,
) {
    /** The exact request body, also shown to the user in the preview. */
    suspend fun payload(): String {
        val history = repository.history()
        return AnalysisPayload.build(
            days = history.days,
            changes = history.changes,
            attempts = history.attempts,
            currentAllowanceMinutes = settings.current.allowanceMinutes,
            today = repository.refresh().date,
        ).toString()
    }

    suspend fun run(): AnalysisOutcome {
        val current = settings.current
        val endpoint = current.analysisEndpoint.trim()
        if (!current.setupComplete || !current.analysisEnabled || !isValidEndpoint(endpoint)) {
            return AnalysisOutcome.SKIPPED
        }
        val response = try {
            transport.post(endpoint, payload())
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            settings.update { it.copy(analysisError = e.message ?: "Network error") }
            return AnalysisOutcome.RETRY_LATER
        } catch (e: RuntimeException) {
            settings.update { it.copy(analysisError = e.message ?: "Request failed") }
            return AnalysisOutcome.FAILED
        }
        val parsed = AnalysisResponse.parse(response, settings.current.allowanceMinutes)
        return if (parsed.isSuccess && settings.current.analysisEnabled) {
            settings.update {
                it.copy(analysisJson = response, analysisAt = clock.wallMillis(), analysisError = null)
            }
            AnalysisOutcome.UPDATED
        } else {
            settings.update { it.copy(analysisError = "The service sent an unreadable answer") }
            AnalysisOutcome.FAILED
        }
    }

    companion object {
        fun isValidEndpoint(endpoint: String): Boolean = runCatching {
            val uri = URI(endpoint)
            uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
        }.getOrDefault(false)
    }
}
