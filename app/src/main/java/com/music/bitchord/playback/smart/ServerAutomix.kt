package com.music.bitchord.playback.smart

import android.util.Log
import com.music.bitchord.data.Http
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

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
 *  - Only an opaque catalogue track id is ever sent: local, WebDAV, SMB and
 *    other path/URI-shaped ids (which embed file paths, hosts and folder
 *    names) never leave the phone, for a lookup or an upload.
 *  - Audio is uploaded only after a lookup miss, only while enabled, and
 *    only on an unmetered network, so it never spends mobile data.
 *  - Redirects are never followed: the URL is user-entered, and a redirect
 *    must not be able to move an upload (or a track id) to another origin.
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

    /** Bounds on anything a server document can make us allocate. */
    private const val MAX_TIMES = 20_000
    private const val MAX_CURVE_POINTS = 10_000
    private const val MAX_CANDIDATES = 256
    private const val MAX_SECTIONS = 1_024
    private const val MAX_VOCAL_SEGMENTS = 4_096
    private const val MAX_STRING_CHARS = 128

    /** A track longer than this is not a track; the document is not evidence. */
    private const val MAX_DURATION_SECONDS = 6 * 60 * 60.0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Attempt bookkeeping, keyed by track *and* server URL: pointing the app
     * at a different server must not inherit another server's backoff, nor
     * its successes.
     */
    private val attempted = ConcurrentHashMap<String, Long>()

    /** Terminal successes per track+URL: never re-asked in this process. */
    private val succeeded = ConcurrentHashMap.newKeySet<String>()

    /** Requests already running: one in flight per track+URL, ever. */
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    /** Global concurrency: at most one upload and two lookups at once. */
    private val uploadSemaphore = Semaphore(1)
    private val lookupSemaphore = Semaphore(2)

    /** Last base URL a wake ping was sent to, and when it answered. */
    @Volatile private var wakeSentFor: String? = null
    @Volatile private var lastHealthOkMs: Long = 0L
    @Volatile private var lastWakeAttemptMs: Long = 0L

    /** Free hosts sleep after idle and take about a minute to wake. */
    private const val WAKE_TIMEOUT_MS = 75_000L
    private const val WAKE_RETRY_DELAY_MS = 10_000L
    private const val HEALTH_FRESH_MS = 10 * 60_000L

    /** Lookup retries while a sleeping host wakes: every ~10s, ~60s total. */
    private const val LOOKUP_RETRY_DELAY_MS = 10_000L
    private const val LOOKUP_RETRY_DEADLINE_MS = 60_000L
    private const val LOOKUP_MAX_RETRIES = 6

    enum class Health { OK, UNREACHABLE, NO_SERVER_URL }

    /**
     * Every client here refuses redirects. The base URL is user-entered and
     * the payload is a track id or the audio itself; a 3xx to another origin
     * (or down to cleartext) is a failed request, not an instruction.
     */
    private fun client(timeoutMs: Long): OkHttpClient =
        Http.transportClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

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

    private suspend fun health(baseUrl: String): Boolean = lookupSemaphore.withPermit {
        runCatching {
            client(WAKE_TIMEOUT_MS)
                .newCall(Request.Builder().url("$baseUrl/health").get().build())
                .execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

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
     * Whether [trackId] is an opaque catalogue id that may be sent to a
     * server. Catalogue ids (YouTube video ids and the like) are short
     * tokens; everything else in this app embeds something private:
     * `webdav:https://host/path`, `smb:host/share/path`, MediaStore
     * `content://…` URIs, `file:` paths and bare filesystem paths. Any id
     * with a slash, a colon, a scheme, whitespace or other non-token
     * characters is refused, so a new id shape fails closed.
     */
    internal fun isOpaqueCatalogId(trackId: String): Boolean =
        trackId.length in 1..MAX_STRING_CHARS &&
            trackId.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' || it == '~' }

    /**
     * A usable base URL, or null. Https only: the app forbids cleartext
     * traffic, and audio plus track ids should not cross a network in plain
     * text anyway. A home server needs a TLS front (a tunnel or reverse
     * proxy) — the settings copy says https. Userinfo, a query and a
     * fragment are refused outright: credentials do not belong in a stored
     * URL, and a query/fragment on a base URL only ever smuggles one past
     * the path checks below.
     */
    internal fun normalizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 2_048) return null
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
        val url = trimmed.toHttpUrlOrNull() ?: return null
        if (url.scheme != "https") return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.query != null || url.fragment != null) return null
        if (url.host.isBlank()) return null
        return url.toString().trimEnd('/')
    }

    /** Enabled, and still pointing at the server this attempt started with. */
    private fun stillCurrent(baseUrl: String): Boolean =
        AppSettings.serverAutomixEnabled.value &&
            normalizeBaseUrl(AppSettings.serverAutomixUrl.value) == baseUrl

    /**
     * Ask the server about [trackId] in the background. [audio] is invoked
     * only on a cache miss when an upload is allowed, and may return null
     * (nothing complete on disk yet) — then this attempt ends and a later
     * request may retry after the cooldown. [onAnalysis] receives the merged
     * result to publish; it is never called on failure.
     * [expectedDurationSeconds], when the caller knows it, is checked
     * against the document's duration so an analysis of a different cut of
     * the recording is not published against this one; when it is not
     * supplied, the on-phone result's duration stands in for the check.
     */
    fun maybeFetch(
        trackId: String,
        expectedDurationSeconds: Double = 0.0,
        audio: () -> ByteArray?,
        current: () -> TrackAnalysis?,
        onAnalysis: (TrackAnalysis) -> Unit,
    ) {
        // Path/URI-shaped ids name local, WebDAV or SMB files; they (and
        // their audio) never go to a server. See isOpaqueCatalogId.
        if (!isOpaqueCatalogId(trackId)) return
        val enabled = AppSettings.serverAutomixEnabled.value
        val base = AppSettings.serverAutomixUrl.value
        val baseUrl = normalizeBaseUrl(base) ?: return
        val key = "$baseUrl\n$trackId"
        // A success is terminal for this track on this server: the merged
        // result is already published and stored, so re-asking after the
        // failure cooldown would only spend the server's (and the
        // listener's) bandwidth to learn the same thing.
        if (key in succeeded) return
        val now = System.currentTimeMillis()
        if (decide(enabled, base, attempted[key], now) != Decision.FETCH) return
        if (!inFlight.add(key)) return
        attempted[key] = now
        pruneBookkeeping(now)
        wake()
        scope.launch {
            try {
                val startedMs = System.currentTimeMillis()
                var lookup = lookupOnce(baseUrl, trackId, expectedDurationSeconds)
                var retries = 0
                while (lookup == Lookup.Failed && retries < LOOKUP_MAX_RETRIES) {
                    // Likely a sleeping free host: the wake ping is already
                    // running, so keep asking about every ten seconds until
                    // roughly a minute has passed. Playback never waits on
                    // this; the on-phone result stays in charge.
                    val elapsed = System.currentTimeMillis() - startedMs
                    if (elapsed >= LOOKUP_RETRY_DEADLINE_MS) break
                    if (!stillCurrent(baseUrl)) {
                        attempted.remove(key)
                        return@launch
                    }
                    delay(minOf(LOOKUP_RETRY_DELAY_MS, LOOKUP_RETRY_DEADLINE_MS - elapsed))
                    if (!stillCurrent(baseUrl)) {
                        attempted.remove(key)
                        return@launch
                    }
                    retries++
                    lookup = lookupOnce(baseUrl, trackId, expectedDurationSeconds)
                }
                val server = (lookup as? Lookup.Hit)?.analysis
                    ?: (if (lookup == Lookup.Miss) {
                        if (!stillCurrent(baseUrl)) {
                            attempted.remove(key)
                            return@launch
                        }
                        uploadSemaphore.withPermit {
                            runCatching {
                                uploadIfAllowed(baseUrl, trackId, expectedDurationSeconds, audio)
                            }.onFailure {
                                Log.d(TAG, "Server upload for $trackId failed: ${it.message}")
                            }.getOrNull()
                        }
                    } else null)
                    ?: return@launch
                // The toggle or the URL may have changed while the request
                // was in flight; a result from a server the listener has
                // since turned off (or replaced) is not published.
                if (!stillCurrent(baseUrl)) {
                    attempted.remove(key)
                    return@launch
                }
                val local = current()
                if (!durationMatches(server.duration, expectedDurationSeconds) ||
                    !durationMatches(server.duration, local?.duration ?: 0.0)
                ) {
                    Log.d(TAG, "Server duration ${server.duration} does not match $trackId")
                    return@launch
                }
                val merged = merge(server, local)
                if (!merged.isUsable) return@launch
                if (!stillCurrent(baseUrl)) {
                    attempted.remove(key)
                    return@launch
                }
                onAnalysis(merged)
                succeeded.add(key)
                attempted.remove(key)
            } finally {
                inFlight.remove(key)
            }
        }
    }

    /** Keep the bookkeeping maps from growing for the life of the process. */
    private fun pruneBookkeeping(nowMs: Long) {
        if (attempted.size > 8_192) {
            attempted.entries.removeIf { nowMs - it.value >= RETRY_AFTER_MS }
        }
        if (succeeded.size > 8_192) succeeded.clear()
    }

    /**
     * Whether a server duration can describe the track the caller means.
     * An unknown expectation (0) checks nothing; a known one allows the
     * slack different cuts and container padding honestly produce.
     */
    internal fun durationMatches(serverSeconds: Double, expectedSeconds: Double): Boolean {
        if (expectedSeconds <= 0 || !expectedSeconds.isFinite()) return true
        return abs(serverSeconds - expectedSeconds) <= maxOf(5.0, expectedSeconds * 0.10)
    }

    private suspend fun lookupOnce(
        baseUrl: String,
        trackId: String,
        expectedDurationSeconds: Double,
    ): Lookup = lookupSemaphore.withPermit {
        runCatching { fetch(baseUrl, trackId, expectedDurationSeconds) }
            .onFailure { Log.d(TAG, "Server lookup for $trackId failed: ${it.message}") }
            .getOrNull() ?: Lookup.Failed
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

    /**
     * Read at most [MAX_RESPONSE_BYTES] of a response body, streaming, so a
     * body with no (or a lying) Content-Length cannot be buffered whole
     * into memory before the cap is noticed. Null past the cap.
     */
    private fun readBounded(body: ResponseBody?): String? {
        if (body == null) return null
        if (body.contentLength() > MAX_RESPONSE_BYTES) return null
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        body.byteStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > MAX_RESPONSE_BYTES) return null
                out.write(buffer, 0, read)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun fetch(baseUrl: String, trackId: String, expectedDurationSeconds: Double): Lookup {
        val encoded = URLEncoder.encode(trackId, "UTF-8")
        val request = Request.Builder().url("$baseUrl/analysis/$encoded").get().build()
        client(LOOKUP_TIMEOUT_MS).newCall(request).execute().use { response ->
            if (response.code == 404) return Lookup.Miss
            if (!response.isSuccessful) return Lookup.Failed
            val text = readBounded(response.body) ?: return Lookup.Failed
            return lookupForCode(
                response.code,
                parse(text, trackId, expectedDurationSeconds),
            )
        }
    }

    private fun uploadIfAllowed(
        baseUrl: String,
        trackId: String,
        expectedDurationSeconds: Double,
        audio: () -> ByteArray?,
    ): TrackAnalysis? {
        // Re-check at upload time: the toggle, URL or network may have
        // changed while the lookup was in flight.
        if (!stillCurrent(baseUrl)) return null
        if (AppSettings.meteredConnection.value != false) return null
        val bytes = audio() ?: return null
        if (!mayUpload(true, metered = false, audioBytes = bytes.size)) return null
        // And again after the audio read, which is the slow part: nothing
        // is sent to a server the listener has since turned off or
        // replaced, and not over a network that has since become metered.
        if (!stillCurrent(baseUrl)) return null
        if (AppSettings.meteredConnection.value != false) return null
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
        return execute(request, UPLOAD_TIMEOUT_MS, trackId, expectedDurationSeconds)
    }

    private fun execute(
        request: Request,
        timeoutMs: Long,
        trackId: String,
        expectedDurationSeconds: Double,
    ): TrackAnalysis? {
        // transportClient, never client: the latter can attach the WebDAV
        // credential on a hostname match, and this URL is user-entered.
        client(timeoutMs).newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) return null
            val text = readBounded(response.body) ?: return null
            return parse(text, trackId, expectedDurationSeconds)
        }
    }

    /**
     * Parse one analysis document. Returns null for anything unusable —
     * wrong version, wrong track, no tempo, no plausible duration —
     * because a bad server answer must read as "no evidence", never as
     * evidence. Every field is type-checked (a string where a number
     * belongs is absent, not coerced), every array and string is capped,
     * and every time is held inside the track's own duration.
     */
    internal fun parse(
        text: String,
        expectedTrackId: String,
        expectedDurationSeconds: Double = 0.0,
    ): TrackAnalysis? {
        if (text.length > MAX_RESPONSE_BYTES) return null
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject
            ?: return null
        // Integral version only: 1.0 or "1" is not contract version 1.
        val version = (root["version"] as? JsonPrimitive)
            ?.takeIf { !it.isString }?.longOrNull ?: return null
        if (version != CONTRACT_VERSION.toLong()) return null
        val trackId = root.string("track_id") ?: return null
        if (trackId != expectedTrackId) return null
        val bpm = root.double("bpm") ?: return null
        if (!bpm.isFinite() || bpm !in 40.0..220.0) return null
        val duration = root.double("duration")
            ?.takeIf { it.isFinite() && it > 0 && it <= MAX_DURATION_SECONDS } ?: return null
        if (!durationMatches(duration, expectedDurationSeconds)) return null

        fun times(name: String): List<Double> =
            root.doubles(name, MAX_TIMES)
                .filter { it.isFinite() && it >= 0 && it <= duration }
                .sorted()
                .distinct()

        fun time(name: String): Double =
            root.double(name)?.takeIf { it.isFinite() && it >= 0 }
                ?.coerceAtMost(duration) ?: 0.0

        fun optionalTime(name: String): Double? =
            root.double(name)?.takeIf { it.isFinite() && it >= 0 }
                ?.coerceAtMost(duration)

        fun candidates(name: String): List<MixCandidate> {
            val array = root[name] as? JsonArray ?: return emptyList()
            return array.take(MAX_CANDIDATES).mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val at = obj.double("time")?.takeIf { it.isFinite() && it in 0.0..duration }
                    ?: return@mapNotNull null
                val score = obj.double("score")?.takeIf { it.isFinite() } ?: 0.0
                MixCandidate(
                    time = at,
                    score = score.coerceIn(0.0, 1.0),
                    type = obj.string("type")?.take(64) ?: "server",
                )
            }.sortedBy { it.time }
        }

        val beats = times("beats")
        val downbeats = times("downbeats")
        val confidence = (root.double("beat_confidence") ?: root.double("confidence") ?: 0.0)
            .takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0

        // Energy and vocal activity are indexed against each other, so
        // they are paired *before* sorting: sorting the curve alone would
        // silently re-attach each vocal value to a different moment.
        val energyRaw = (root["energy_curve"] as? JsonArray)
            ?.take(MAX_CURVE_POINTS)
            ?.map { element ->
                val obj = element as? JsonObject ?: return@map null
                val at = obj.double("time")?.takeIf { it.isFinite() && it in 0.0..duration }
                    ?: return@map null
                val value = obj.double("energy")?.takeIf { it.isFinite() }
                    ?: return@map null
                EnergySample(at, value.coerceIn(-1_000_000.0, 1_000_000.0))
            } ?: emptyList()
        val vocalRaw = root.doubles("vocal_activity", MAX_CURVE_POINTS)
        val paired = if (vocalRaw.size == energyRaw.size && energyRaw.all { it != null }) {
            energyRaw.filterNotNull().zip(vocalRaw) { sample, vocal ->
                sample to (if (vocal.isFinite()) vocal.coerceIn(0.0, 1.0) else 0.0)
            }.sortedBy { it.first.time }
        } else {
            energyRaw.filterNotNull().sortedBy { it.time }.map { it to null }
        }
        val energy = paired.map { it.first }
        val vocal = if (paired.all { it.second != null }) {
            paired.mapNotNull { it.second }
        } else {
            emptyList()
        }

        // beat_interval is redundant with bpm; one that disagrees with it
        // wildly is not a measurement, so the derived value stands instead.
        val derivedInterval = 60.0 / bpm
        val beatInterval = root.double("beat_interval")
            ?.takeIf { it.isFinite() && it in derivedInterval * 0.8..derivedInterval * 1.25 }
            ?: derivedInterval

        // key_detail's Camelot code, when present and recognised, is the
        // canonical key: it carries mode unambiguously, which a free-form
        // key string may not. It is translated to the "C major" spelling
        // the planner reads.
        val camelotKey = (root["key_detail"] as? JsonObject)
            ?.string("camelot")?.trim()?.uppercase()
            ?.let { CAMELOT_KEYS[it] }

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
            beatInterval = beatInterval,
            beatConfidence = confidence,
            downbeats = downbeats,
            phraseBoundaries = times("phrase_boundaries").ifEmpty { sectionStarts(root, duration) },
            firstBeat = time("first_beat").takeIf { it > 0 } ?: beats.firstOrNull() ?: 0.0,
            key = camelotKey ?: root.string("key")?.take(64) ?: "",
            keyConfidence = (root.double("key_confidence") ?: 0.0)
                .takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0,
            audibleStartTime = optionalTime("audible_start"),
            pickupTime = optionalTime("pickup"),
            introEndTime = time("intro_end"),
            contentEndTime = time("content_end"),
            outroStartTime = time("outro_start"),
            mixInTime = time("mix_in"),
            mixOutTime = time("mix_out"),
            mixInCandidates = candidates("mix_in_candidates"),
            mixOutCandidates = candidates("mix_out_candidates"),
            energyCurve = energy,
            vocalActivityMask = vocal,
            vocalProbability = (root.double("vocal_probability") ?: 0.0)
                .takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0,
            vocalWindows = vocalWindows(root, duration),
            headBeats = side(0.0, minOf(duration, 60.0)),
            tailBeats = side(tailFrom, duration),
        )
    }

    /** Camelot code -> the key spelling the transition planner parses. */
    private val CAMELOT_KEYS = mapOf(
        "1A" to "G♯ minor", "2A" to "E♭ minor", "3A" to "B♭ minor",
        "4A" to "F minor", "5A" to "C minor", "6A" to "G minor",
        "7A" to "D minor", "8A" to "A minor", "9A" to "E minor",
        "10A" to "B minor", "11A" to "F♯ minor", "12A" to "C♯ minor",
        "1B" to "B major", "2B" to "F♯ major", "3B" to "D♭ major",
        "4B" to "A♭ major", "5B" to "E♭ major", "6B" to "B♭ major",
        "7B" to "F major", "8B" to "C major", "9B" to "G major",
        "10B" to "D major", "11B" to "A major", "12B" to "E major",
    )

    /**
     * Server vocal segments as planner windows: each segment becomes a
     * 1 fps window at its mean activity, so loop/vocal-clash logic that
     * reads vocalWindows works on server evidence too. Local windows win
     * in merge() when the phone measured them itself. The total seconds
     * allocated across all windows is capped at the track's duration, so
     * a document of thousands of hour-long segments allocates no more
     * than one window per second of track.
     */
    private fun vocalWindows(root: JsonObject, duration: Double): List<CurveWindow> {
        val array = root["vocal_segments"] as? JsonArray ?: return emptyList()
        val windows = mutableListOf<CurveWindow>()
        var allocatedSeconds = 0
        val budgetSeconds = duration.toInt().coerceAtLeast(1)
        for (element in array.take(MAX_VOCAL_SEGMENTS)) {
            if (allocatedSeconds >= budgetSeconds) break
            val obj = element as? JsonObject ?: continue
            val start = obj.double("start")?.takeIf { it.isFinite() && it in 0.0..duration }
                ?: continue
            val end = obj.double("end")?.takeIf { it.isFinite() && it > start }
                ?: continue
            val cappedEnd = minOf(end, duration)
            val seconds = (cappedEnd - start).toInt()
                .coerceIn(1, budgetSeconds - allocatedSeconds)
            val mean = (obj.double("mean") ?: 1.0)
                .takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)?.toFloat() ?: 1.0f
            windows += CurveWindow(start, 1.0, FloatArray(seconds) { mean })
            allocatedSeconds += seconds
        }
        return windows.sortedBy { it.startTime }
    }

    private fun sectionStarts(root: JsonObject, duration: Double): List<Double> {
        val array = root["sections"] as? JsonArray ?: return emptyList()
        return array.take(MAX_SECTIONS).mapNotNull { element ->
            (element as? JsonObject)?.double("start")
                ?.takeIf { it.isFinite() && it in 0.0..duration }
        }.sorted().distinct()
    }

    /**
     * Server evidence wins where it is strong; on-phone evidence fills the
     * gaps (vocal/level windows and the low-band curve have no server
     * equivalent yet). A missing or unusable local result merges to the
     * server alone. A *weak* server answer — low beat confidence, or no
     * beat grid to speak of — does not overwrite a rich on-phone
     * measurement's tempo, first beat or grids: a server that barely
     * measured the track must not talk the phone out of evidence it
     * actually has.
     */
    internal fun merge(server: TrackAnalysis, local: TrackAnalysis?): TrackAnalysis {
        if (local == null || !local.isUsable) return server
        val serverStrong = server.beatConfidence >= 0.5 &&
            (server.headBeats != null || server.tailBeats != null || server.downbeats.size >= 4)
        val localRich = local.beatConfidence >= 0.5 &&
            (local.headBeats != null || local.tailBeats != null || local.downbeats.size >= 4)
        val keepLocalTempo = localRich && !serverStrong
        return server.copy(
            duration = if (server.duration > 0) server.duration else local.duration,
            bpm = if (keepLocalTempo) local.bpm else server.bpm,
            beatInterval = if (keepLocalTempo) local.beatInterval else server.beatInterval,
            beatConfidence = if (keepLocalTempo) local.beatConfidence else server.beatConfidence,
            firstBeat = if (keepLocalTempo && local.firstBeat > 0) {
                local.firstBeat
            } else {
                server.firstBeat
            },
            downbeats = when {
                keepLocalTempo && local.downbeats.isNotEmpty() -> local.downbeats
                else -> server.downbeats.ifEmpty { local.downbeats }
            },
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
            headBeats = if (keepLocalTempo) {
                local.headBeats ?: server.headBeats
            } else {
                server.headBeats ?: local.headBeats
            },
            tailBeats = if (keepLocalTempo) {
                local.tailBeats ?: server.tailBeats
            } else {
                server.tailBeats ?: local.tailBeats
            },
            vocalWindows = local.vocalWindows.ifEmpty { server.vocalWindows },
            levelWindows = local.levelWindows,
        )
    }

    /** A JSON number field, or null: strings/booleans/objects are absent. */
    private fun JsonObject.double(name: String): Double? =
        (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

    /** A JSON string field, capped, or null: numbers are not strings. */
    private fun JsonObject.string(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }
            ?.contentOrNull?.takeIf { it.length <= MAX_STRING_CHARS }

    /**
     * A JSON number array, capped at [cap] entries. Non-number entries
     * become NaN rather than being dropped, so positions — which the
     * vocal mask's indexing depends on — never shift.
     */
    private fun JsonObject.doubles(name: String, cap: Int): List<Double> {
        val array = this[name] as? JsonArray ?: return emptyList()
        return array.take(cap).map { element ->
            (element as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
                ?: Double.NaN
        }
    }
}
