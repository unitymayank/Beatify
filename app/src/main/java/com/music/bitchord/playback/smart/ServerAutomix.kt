package com.music.bitchord.playback.smart

import android.util.Log
import com.music.bitchord.data.Http
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Optional server-side Automix analysis: the same [TrackAnalysis] the phone
 * computes, measured on a server the listener points the app at, so heavier
 * models than a phone can run still feed the transition planner.
 *
 * Contract (version 1, see docs/automix-server-client.md):
 *  - `GET {base}/analysis/{track_id}` -> 200 analysis JSON, or 404.
 *  - `POST {base}/analyze` multipart `track_id` + `audio` -> 200 analysis JSON.
 * Analysis JSON fields mirror [TrackAnalysis]: version, track_id, duration,
 * bpm, beat_interval, beat_confidence, beats, downbeats, phrase_boundaries,
 * first_beat, key, key_confidence, audible_start, pickup, intro_end,
 * content_end, outro_start, mix_in, mix_out, mix_in_candidates,
 * mix_out_candidates, sections, energy_curve, vocal_activity,
 * vocal_probability, loudness, confidence. Unknown fields are ignored;
 * missing fields degrade exactly like a partial on-phone analysis.
 *
 * Rules that keep this safe to leave on:
 *  - Off by default; the Beatify server URL is prefilled in settings, but nothing leaves the phone
 *    until the listener enables it and enters their server.
 *  - Only the track id is sent for a cache lookup. Audio is uploaded only
 *    after a lookup miss, only while enabled, and only on an unmetered
 *    network, so it never spends mobile data.
 *  - It runs beside on-phone analysis, never instead of waiting for it: any
 *    failure (offline, slow, wrong JSON, wrong track) simply leaves the
 *    on-phone result in charge.
 */
object ServerAutomix {

    private const val TAG = "ServerAutomix"
    const val CONTRACT_VERSION = 1

    /** A cache lookup must answer fast or not at all; the transition will not wait. */
    private const val LOOKUP_TIMEOUT_MS = 4_000L

    /** Upload plus server analysis is slower, but still bounded. */
    private const val UPLOAD_TIMEOUT_MS = 45_000L

    /** Refuse absurd payloads rather than parsing them into memory. */
    private const val MAX_RESPONSE_BYTES = 512 * 1024

    /** Largest audio upload; bigger files stay on-phone only. */
    const val MAX_UPLOAD_BYTES = 25 * 1024 * 1024

    /** After a failure, wait this long before asking the server again. */
    private const val RETRY_AFTER_MS = 5 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val attempted = ConcurrentHashMap<String, Long>()

    /** Tracks with a request already running: one in flight per track, ever. */
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    /** Last base URL a wake ping was sent to, and when it answered. */
    @Volatile private var wakeSentFor: String? = null
    @Volatile private var lastHealthOkMs: Long = 0L
    @Volatile private var lastWakeAttemptMs: Long = 0L

    /** Free hosts sleep after idle and take about a minute to wake. */
    private const val WAKE_TIMEOUT_MS = 75_000L
    private const val WAKE_RETRY_DELAY_MS = 20_000L
    private const val HEALTH_FRESH_MS = 10 * 60_000L

    enum class Health { OK, UNREACHABLE, NO_SERVER_URL }

    /**
     * Ping /health once (deduped per URL) so a sleeping free host is awake
     * before the first transition needs it. Fire-and-forget, never blocks.
     */
    fun wake() {
        if (!AppSettings.serverAutomixEnabled.value) return
        val baseUrl = normalizeBaseUrl(AppSettings.serverAutomixUrl.value) ?: return
        val now = System.currentTimeMillis()
        if (wakeSentFor == baseUrl &&
            (now - lastHealthOkMs < HEALTH_FRESH_MS ||
                now - lastWakeAttemptMs < WAKE_RETRY_DELAY_MS)) return
        wakeSentFor = baseUrl
        lastWakeAttemptMs = now
        scope.launch { if (health(baseUrl)) lastHealthOkMs = System.currentTimeMillis() }
    }

    /** Settings "test connection": long timeout, because cold start is slow. */
    fun testConnection(onResult: (Health) -> Unit) {
        val baseUrl = normalizeBaseUrl(AppSettings.serverAutomixUrl.value)
        if (baseUrl == null) { onResult(Health.NO_SERVER_URL); return }
        scope.launch {
            val ok = health(baseUrl)
            if (ok) { wakeSentFor = baseUrl; lastHealthOkMs = System.currentTimeMillis() }
            onResult(if (ok) Health.OK else Health.UNREACHABLE)
        }
    }

    private fun health(baseUrl: String): Boolean = runCatching {
        val client = Http.transportClient.newBuilder()
            .callTimeout(WAKE_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
        client.newCall(Request.Builder().url("$baseUrl/health").get().build())
            .execute().use { it.isSuccessful }
    }.getOrDefault(false)

    private val json = Json { ignoreUnknownKeys = true }

    /** Why a server attempt did or did not happen; pure, for tests. */
    enum class Decision { FETCH, DISABLED, NO_SERVER_URL, RECENTLY_TRIED }

    internal fun decide(
        enabled: Boolean,
        serverUrl: String,
        lastAttemptMs: Long?,
        nowMs: Long,
    ): Decision = when {
        !enabled -> Decision.DISABLED
        normalizeBaseUrl(serverUrl) == null -> Decision.NO_SERVER_URL
        lastAttemptMs != null && nowMs - lastAttemptMs < RETRY_AFTER_MS -> Decision.RECENTLY_TRIED
        else -> Decision.FETCH
    }

    /** Audio may leave the phone only when enabled and the network is unmetered. */
    internal fun mayUpload(enabled: Boolean, metered: Boolean?, audioBytes: Int): Boolean =
        enabled && metered == false && audioBytes in 1..MAX_UPLOAD_BYTES

    /**
     * A usable base URL, or null. Https only: the app forbids cleartext
     * traffic, and audio plus track ids should not cross a network in plain
     * text anyway. A home server needs a TLS front (a tunnel or reverse
     * proxy) — the settings copy says https.
     */
    internal fun normalizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (!lower.startsWith("https://")) return null
        val host = trimmed.substringAfter("://").substringBefore('/').substringBefore(':')
        if (host.isBlank() || host.any { it.isWhitespace() }) return null
        return trimmed
    }

    /**
     * Ask the server about [trackId] in the background. [audio] is invoked
     * only on a cache miss when an upload is allowed, and may return null
     * (nothing complete on disk yet) — then this attempt ends and a later
     * request may retry after the cooldown. [onAnalysis] receives the merged
     * result to publish; it is never called on failure.
     */
    fun maybeFetch(
        trackId: String,
        audio: () -> ByteArray?,
        current: () -> TrackAnalysis?,
        onAnalysis: (TrackAnalysis) -> Unit,
    ) {
        val enabled = AppSettings.serverAutomixEnabled.value
        val base = AppSettings.serverAutomixUrl.value
        val now = System.currentTimeMillis()
        if (decide(enabled, base, attempted[trackId], now) != Decision.FETCH) return
        val baseUrl = normalizeBaseUrl(base) ?: return
        if (!inFlight.add(trackId)) return
        attempted[trackId] = now
        wake()
        scope.launch {
            try {
                var lookup = runCatching { fetch(baseUrl, trackId) }
                    .onFailure { Log.d(TAG, "Server lookup for $trackId failed: ${it.message}") }
                    .getOrNull() ?: Lookup.Failed
                if (lookup == Lookup.Failed) {
                    // Likely a sleeping free host: the wake ping is already
                    // running, so wait once and ask again. Playback never
                    // waits on this; the on-phone result stays in charge.
                    delay(WAKE_RETRY_DELAY_MS)
                    lookup = runCatching { fetch(baseUrl, trackId) }.getOrNull()
                        ?: Lookup.Failed
                }
                val server = (lookup as? Lookup.Hit)?.analysis
                    ?: (if (lookup == Lookup.Miss) {
                        runCatching { uploadIfAllowed(baseUrl, trackId, audio) }
                            .onFailure {
                                Log.d(TAG, "Server upload for $trackId failed: ${it.message}")
                            }.getOrNull()
                    } else null)
                    ?: return@launch
                val merged = merge(server, current())
                if (merged.isUsable) onAnalysis(merged)
            } finally {
                inFlight.remove(trackId)
            }
        }
    }

    /** A lookup answer: cached analysis, definite miss (upload may follow),
     *  or failure (sleeping host / offline — retry after wake, never upload
     *  blind, that would waste data on a server that is not answering). */
    internal sealed interface Lookup {
        data class Hit(val analysis: TrackAnalysis) : Lookup
        data object Miss : Lookup
        data object Failed : Lookup
    }

    internal fun lookupForCode(code: Int, parsed: TrackAnalysis?): Lookup = when {
        code == 404 -> Lookup.Miss
        code in 200..299 && parsed != null -> Lookup.Hit(parsed)
        else -> Lookup.Failed
    }

    private fun fetch(baseUrl: String, trackId: String): Lookup {
        val encoded = URLEncoder.encode(trackId, "UTF-8")
        val request = Request.Builder().url("$baseUrl/analysis/$encoded").get().build()
        val client = Http.transportClient.newBuilder()
            .callTimeout(LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return Lookup.Miss
            if (!response.isSuccessful) return Lookup.Failed
            val body = response.body ?: return Lookup.Failed
            if (body.contentLength() > MAX_RESPONSE_BYTES) return Lookup.Failed
            val text = body.string()
            if (text.length > MAX_RESPONSE_BYTES) return Lookup.Failed
            return lookupForCode(response.code, parse(text, trackId))
        }
    }

    private fun uploadIfAllowed(
        baseUrl: String,
        trackId: String,
        audio: () -> ByteArray?,
    ): TrackAnalysis? {
        // Re-check at upload time: the toggle or network may have changed
        // while the lookup was in flight.
        if (!AppSettings.serverAutomixEnabled.value) return null
        if (AppSettings.meteredConnection.value != false) return null
        val bytes = audio() ?: return null
        if (!mayUpload(true, metered = false, audioBytes = bytes.size)) return null
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("track_id", trackId)
            .addFormDataPart(
                "audio",
                "audio",
                bytes.toRequestBody("application/octet-stream".toMediaType()),
            )
            .build()
        val request = Request.Builder().url("$baseUrl/analyze").post(body).build()
        return execute(request, UPLOAD_TIMEOUT_MS, trackId)
    }

    private fun execute(request: Request, timeoutMs: Long, trackId: String): TrackAnalysis? {
        // transportClient, never client: the latter can attach the WebDAV
        // credential on a hostname match, and this URL is user-entered.
        val client = Http.transportClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            if (body.contentLength() > MAX_RESPONSE_BYTES) return null
            val text = body.string()
            if (text.length > MAX_RESPONSE_BYTES) return null
            return parse(text, trackId)
        }
    }

    /**
     * Parse one analysis document. Returns null for anything unusable —
     * wrong version, wrong track, no tempo — because a bad server answer
     * must read as "no evidence", never as evidence.
     */
    internal fun parse(text: String, expectedTrackId: String): TrackAnalysis? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val version = root.double("version")?.toInt() ?: return null
        if (version != CONTRACT_VERSION) return null
        val trackId = root.string("track_id") ?: return null
        if (trackId != expectedTrackId) return null
        val bpm = root.double("bpm") ?: return null
        if (!bpm.isFinite() || bpm !in 40.0..220.0) return null
        val duration = root.double("duration")?.takeIf { it.isFinite() && it > 0 } ?: 0.0

        fun times(name: String): List<Double> =
            root.doubles(name)
                .filter { it.isFinite() && it >= 0 && (duration == 0.0 || it <= duration + 1.0) }
                .sorted()
                .distinct()

        fun time(name: String): Double =
            root.double(name)?.takeIf { it.isFinite() && it >= 0 } ?: 0.0

        fun candidates(name: String): List<MixCandidate> {
            val array = root[name] as? JsonArray ?: return emptyList()
            return array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val at = obj.double("time")?.takeIf { it.isFinite() && it >= 0 }
                    ?: return@mapNotNull null
                MixCandidate(
                    time = at,
                    score = (obj.double("score") ?: 0.0).coerceIn(0.0, 1.0),
                    type = obj.string("type") ?: "server",
                )
            }.sortedBy { it.time }
        }

        val beats = times("beats")
        val downbeats = times("downbeats")
        val confidence = (root.double("beat_confidence") ?: root.double("confidence") ?: 0.0)
            .coerceIn(0.0, 1.0)
        val energy = (root["energy_curve"] as? JsonArray)?.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val at = obj.double("time")?.takeIf { it.isFinite() && it >= 0 }
                ?: return@mapNotNull null
            val value = obj.double("energy")?.takeIf { it.isFinite() } ?: return@mapNotNull null
            EnergySample(at, value)
        }?.sortedBy { it.time } ?: emptyList()
        val vocal = root.doubles("vocal_activity").map { it.coerceIn(0.0, 1.0) }

        // Head/tail grids from the whole-track beats, split like the phone
        // analyzer keeps them: opening for mix-in, last minute for mix-out.
        fun side(from: Double, to: Double): BeatSide? {
            val inWindow = beats.filter { it in from..to }
            if (inWindow.size < 4) return null
            return BeatSide(
                beats = inWindow,
                downbeats = downbeats.filter { it in from..to },
                bpm = bpm,
                confidence = confidence,
            )
        }
        val tailFrom = if (duration > 60) duration - 60 else 0.0

        return TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            trackId = trackId,
            duration = duration,
            bpm = bpm,
            beatInterval = root.double("beat_interval")?.takeIf { it.isFinite() && it > 0 }
                ?: 60.0 / bpm,
            beatConfidence = confidence,
            downbeats = downbeats,
            phraseBoundaries = times("phrase_boundaries").ifEmpty { sectionStarts(root) },
            firstBeat = time("first_beat").takeIf { it > 0 } ?: beats.firstOrNull() ?: 0.0,
            key = root.string("key") ?: "",
            keyConfidence = (root.double("key_confidence") ?: 0.0).coerceIn(0.0, 1.0),
            audibleStartTime = root.double("audible_start")?.takeIf { it.isFinite() && it >= 0 },
            pickupTime = root.double("pickup")?.takeIf { it.isFinite() && it >= 0 },
            introEndTime = time("intro_end"),
            contentEndTime = time("content_end"),
            outroStartTime = time("outro_start"),
            mixInTime = time("mix_in"),
            mixOutTime = time("mix_out"),
            mixInCandidates = candidates("mix_in_candidates"),
            mixOutCandidates = candidates("mix_out_candidates"),
            energyCurve = energy,
            vocalActivityMask = if (vocal.size == energy.size) vocal else emptyList(),
            vocalProbability = (root.double("vocal_probability") ?: 0.0).coerceIn(0.0, 1.0),
            vocalWindows = vocalWindows(root, duration),
            headBeats = side(0.0, minOf(duration, 60.0).takeIf { it > 0 } ?: 60.0),
            tailBeats = side(tailFrom, if (duration > 0) duration else Double.MAX_VALUE),
        )
    }

    /**
     * Server vocal segments as planner windows: each segment becomes a
     * 1 fps window at its mean activity, so loop/vocal-clash logic that
     * reads vocalWindows works on server evidence too. Local windows win
     * in merge() when the phone measured them itself.
     */
    private fun vocalWindows(root: JsonObject, duration: Double): List<CurveWindow> {
        val array = root["vocal_segments"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val start = obj.double("start")?.takeIf { it.isFinite() && it >= 0 }
                ?: return@mapNotNull null
            val end = obj.double("end")?.takeIf { it.isFinite() && it > start }
                ?: return@mapNotNull null
            val cappedEnd = if (duration > 0) minOf(end, duration) else end
            val seconds = (cappedEnd - start).toInt().coerceIn(1, 3600)
            val mean = (obj.double("mean") ?: 1.0).coerceIn(0.0, 1.0).toFloat()
            CurveWindow(start, 1.0, FloatArray(seconds) { mean })
        }.sortedBy { it.startTime }
    }

    private fun sectionStarts(root: JsonObject): List<Double> {
        val array = root["sections"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            (element as? JsonObject)?.double("start")?.takeIf { it.isFinite() && it >= 0 }
        }.sorted().distinct()
    }

    /**
     * Server evidence wins where it exists; on-phone evidence fills the gaps
     * (vocal/level windows and the low-band curve have no server equivalent
     * yet). A missing or unusable local result merges to the server alone.
     */
    internal fun merge(server: TrackAnalysis, local: TrackAnalysis?): TrackAnalysis {
        if (local == null || !local.isUsable) return server
        return server.copy(
            duration = if (server.duration > 0) server.duration else local.duration,
            downbeats = server.downbeats.ifEmpty { local.downbeats },
            phraseBoundaries = server.phraseBoundaries.ifEmpty { local.phraseBoundaries },
            key = server.key.ifEmpty { local.key },
            keyConfidence = if (server.key.isNotEmpty()) server.keyConfidence else local.keyConfidence,
            audibleStartTime = server.audibleStartTime ?: local.audibleStartTime,
            pickupTime = server.pickupTime ?: local.pickupTime,
            introEndTime = if (server.introEndTime > 0) server.introEndTime else local.introEndTime,
            contentEndTime = if (server.contentEndTime > 0) server.contentEndTime else local.contentEndTime,
            outroStartTime = if (server.outroStartTime > 0) server.outroStartTime else local.outroStartTime,
            mixInTime = if (server.mixInTime > 0) server.mixInTime else local.mixInTime,
            mixOutTime = if (server.mixOutTime > 0) server.mixOutTime else local.mixOutTime,
            mixInCandidates = server.mixInCandidates.ifEmpty { local.mixInCandidates },
            mixOutCandidates = server.mixOutCandidates.ifEmpty { local.mixOutCandidates },
            energyCurve = server.energyCurve.ifEmpty { local.energyCurve },
            lowEnergyCurve = local.lowEnergyCurve,
            vocalActivityMask = server.vocalActivityMask.ifEmpty {
                if (local.vocalActivityMask.size == (server.energyCurve.ifEmpty { local.energyCurve }).size) {
                    local.vocalActivityMask
                } else {
                    emptyList()
                }
            },
            vocalProbability = if (server.vocalProbability > 0) {
                server.vocalProbability
            } else {
                local.vocalProbability
            },
            headBeats = server.headBeats ?: local.headBeats,
            tailBeats = server.tailBeats ?: local.tailBeats,
            vocalWindows = local.vocalWindows.ifEmpty { server.vocalWindows },
            levelWindows = local.levelWindows,
        )
    }

    private fun JsonObject.double(name: String): Double? =
        this[name]?.jsonPrimitive?.doubleOrNull

    private fun JsonObject.string(name: String): String? =
        this[name]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.doubles(name: String): List<Double> {
        val array = this[name] as? JsonArray ?: return emptyList()
        return array.mapNotNull { it.jsonPrimitive.doubleOrNull }
    }
}
