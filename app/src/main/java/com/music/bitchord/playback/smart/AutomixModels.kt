package com.music.bitchord.playback.smart

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.Http
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AutomixBeatModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

/**
 * Automix's ONNX models, fetched from a GitHub release instead of riding in
 * every APK.
 *
 * The beat model comes in two precisions of the same Beat This! final0
 * checkpoint — [BEAT_STANDARD] (int8, about 23 MB, the original) and
 * [BEAT_PRO] (full float precision, about 83 MB) — and the listener picks one
 * in Settings. The vocal model is shared. Most installs never turn Automix
 * on, so shipping any of them made every download and every update larger
 * for a feature few use. They are fetched into the same `filesDir` paths the
 * APK used to unpack them to — so anyone who had Automix running before
 * keeps their copies and downloads nothing.
 *
 * The selected beat model is preferred; while it is missing or failing, the
 * other downloaded model stands in, and with neither on disk Automix falls
 * back to plain crossfades, exactly as it does for any other analysis
 * failure. Playback never waits on any of this.
 */
object AutomixModels {

    class Model(val fileName: String, val bytes: Long, val sha256: String) {
        /** A downloaded copy is kept only when size and hash both match the pinned values. */
        fun matches(downloadedBytes: Long, downloadedSha256: String): Boolean =
            downloadedBytes == bytes && downloadedSha256.equals(sha256, ignoreCase = true)
    }

    /** Download progress across every missing model, clamped for the settings row. */
    internal fun downloadFraction(doneBytes: Long, totalBytes: Long): Float =
        if (totalBytes <= 0) 0f else (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)

    /**
     * Where the weights are fetched from, tried in order. They are the same
     * files the repository keeps in `app/src/main/assets`, read at this
     * build's own release tag, so they exist for every build that is published
     * and need no release asset.
     *
     * The earlier source, `releases/latest/download/model_<file>`, never
     * worked: no release ever carried those assets, and "latest" skips
     * prereleases and lands on the newest stable release, which is a desktop
     * one. That was an HTTP 404 on every attempt.
     *
     * A copy is only kept if it matches the size and SHA-256 below, so new
     * weights need a new app version. On disk they keep the plain names.
     */
    private const val RAW_BASE = "https://raw.githubusercontent.com/unitymayank/Beatify"
    private const val ASSET_DIR = "app/src/main/assets"

    private fun sources(model: Model): List<String> = buildList {
        add("$RAW_BASE/v${BuildConfig.VERSION_NAME}/$ASSET_DIR/${model.fileName}")
        add("$RAW_BASE/main/$ASSET_DIR/${model.fileName}")
        // The Pro weights are not kept in the repository (83 MB); their
        // published ONNX conversion is fetched from its Hugging Face repo.
        // Size + SHA-256 pinning below still decides what is kept.
        if (model.fileName == BeatTracker.PRO_MODEL_ASSET) {
            add("https://huggingface.co/Chokkov/beat-this-onnx/resolve/main/${model.fileName}")
        }
    }

    /** The original model: final0 with int8-quantized MatMuls. */
    val BEAT_STANDARD = Model(
        BeatTracker.MODEL_ASSET,
        23_138_816,
        "7801f9c1adfd5ff193f37ececa3320bf1fda1ddee2bf7de341cea4c25ffd0acd",
    )

    /**
     * The same final0 checkpoint at full float precision. Same graph shape —
     * `[1, frames, 128]` log-mel in, beat/downbeat logits out — so the tracker
     * reads it unchanged; only the weights are unquantized. The size and hash
     * are the published ONNX conversion's, verified against the file itself.
     */
    val BEAT_PRO = Model(
        BeatTracker.PRO_MODEL_ASSET,
        83_162_700,
        "a7e2c68b27f9db6a73416017f784ea8551a01373f4955a98db018827760c4a14",
    )
    val VOCALS = Model(
        VocalTracker.MODEL_ASSET,
        9_054_206,
        "a2be987b55a29bc149d3a6ae99b08175d81f85ee292a8ea21f96c3a473bc94cb",
    )

    /** Kept for callers that only ever meant the original model. */
    val BEAT: Model get() = BEAT_STANDARD

    fun beatModel(choice: AutomixBeatModel): Model = when (choice) {
        AutomixBeatModel.STANDARD -> BEAT_STANDARD
        AutomixBeatModel.PRO -> BEAT_PRO
    }

    /**
     * The beat models to try, best first: the selected one, then the other as
     * fallback. Pure, so the order is testable without a disk.
     */
    internal fun beatCandidates(choice: AutomixBeatModel): List<Model> =
        listOf(beatModel(choice), beatModel(choice.other))

    /** The first candidate actually on disk, or null for plain crossfades. */
    internal fun resolveBeatModel(choice: AutomixBeatModel, present: Set<Model>): Model? =
        beatCandidates(choice).firstOrNull { it in present }

    /** What one beat-model choice downloads: that model plus the shared vocals. */
    fun totalBytes(choice: AutomixBeatModel): Long = beatModel(choice).bytes + VOCALS.bytes

    sealed interface State {
        data object Ready : State
        /** Not on disk, and nothing fetching them: Automix is off, or has not asked yet. */
        data object Missing : State
        data class Downloading(val fraction: Float) : State
        data object Failed : State
    }

    private val _states = MutableStateFlow<Map<AutomixBeatModel, State>>(
        AutomixBeatModel.entries.associateWith { State.Missing },
    )

    /** Download state per beat-model choice, for the two settings rows. */
    val states: StateFlow<Map<AutomixBeatModel, State>> = _states.asStateFlow()

    private fun setState(choice: AutomixBeatModel, state: State) {
        _states.value = _states.value + (choice to state)
    }

    private const val TAG = "AutomixModels"

    /** After a failed fetch, how long an analysis pass waits before trying again on its own. */
    private const val RETRY_AFTER_MS = 2 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    @Volatile private var filesDir: File? = null
    private var job: Job? = null
    private val queued = ArrayDeque<AutomixBeatModel>()
    private var failedAt = 0L

    /**
     * Called once at launch. Settles whether the models are already here and,
     * whenever Automix is (or becomes) on without them, starts fetching them.
     */
    fun install(context: Context) {
        synchronized(lock) {
            if (filesDir != null) return
            filesDir = context.applicationContext.filesDir
        }
        refreshStates()
        scope.launch {
            AppSettings.smartFadeEnabled.collect { on ->
                // Switching Automix on is the user asking for it now, so a
                // recent failure does not hold this attempt back.
                if (on) request(AppSettings.automixBeatModel.value, force = true)
            }
        }
        scope.launch {
            AppSettings.automixBeatModel.collect { choice ->
                // Picking a model while Automix is on is asking for it now;
                // the other model covers analysis until it lands.
                if (AppSettings.smartFadeEnabled.value) request(choice, force = true)
            }
        }
    }

    /**
     * The path of [model] on disk, for a tracker about to open it.
     *
     * Throws [FileNotFoundException] while it is not there — the trackers treat
     * that like any unreadable model and produce nothing — and makes sure a
     * fetch is under way so a later pass finds it.
     */
    fun path(model: Model): String {
        val file = fileFor(model) ?: throw FileNotFoundException("AutomixModels.install was never called")
        if (isPresent(model)) return file.absolutePath
        if (model == VOCALS) request(AppSettings.automixBeatModel.value, force = false)
        throw FileNotFoundException("${model.fileName} has not been downloaded yet")
    }

    /**
     * The beat-model paths to try, selected first: every downloaded model, in
     * preference order. Empty means plain crossfades. Asking also makes sure
     * the selected model is being fetched, so a later pass finds it.
     */
    fun beatPaths(): List<String> {
        val choice = AppSettings.automixBeatModel.value
        val present = beatCandidates(choice).filter(::isPresent)
        if (!isPresent(beatModel(choice))) request(choice, force = false)
        return present.mapNotNull { fileFor(it)?.absolutePath }
    }

    /** True while [choice]'s model is on disk, for the settings delete flow. */
    fun isDownloaded(choice: AutomixBeatModel): Boolean = isPresent(beatModel(choice))

    /** Settings' Download / Retry for one choice: fetch it (and vocals) now. */
    fun download(choice: AutomixBeatModel) = request(choice, force = true)

    /**
     * Settings' Delete for one choice: removes that beat model (and any
     * half-finished download) to free the space. The shared vocal model and
     * the other beat model stay. Refused while that model is downloading.
     * If the deleted model was the selected one and no fallback is on disk,
     * the caller turns Automix off first, or the next analysis pass would
     * fetch it straight back.
     */
    fun delete(choice: AutomixBeatModel): Boolean {
        synchronized(lock) {
            if (_states.value[choice] is State.Downloading) return false
            val model = beatModel(choice)
            fileFor(model)?.let { file ->
                file.delete()
                File(file.parentFile, "${model.fileName}.part").delete()
            }
            queued.remove(choice)
            failedAt = 0L
        }
        refreshStates()
        Log.i(TAG, "Automix ${choice.name} model deleted")
        return true
    }

    /** Re-reads the disk into [states], keeping any download in flight. */
    private fun refreshStates() {
        for (choice in AutomixBeatModel.entries) {
            val current = _states.value[choice]
            if (current is State.Downloading) continue
            val ready = isPresent(beatModel(choice)) && isPresent(VOCALS)
            // A failure stays visible until a retry succeeds; refreshing the
            // other row must not quietly turn Retry back into Download.
            if (current is State.Failed && !ready) continue
            setState(choice, if (ready) State.Ready else State.Missing)
        }
    }

    private fun fileFor(model: Model): File? = filesDir?.let { File(it, model.fileName) }

    /**
     * A file of exactly the published size is taken as the model. Every copy
     * this class writes is checked against its SHA-256 before it is renamed
     * into place, and the copies older versions unpacked from the APK are the
     * same bytes; a copy cut short by a crash mid-unpack is the wrong size and
     * gets fetched again.
     */
    private fun isPresent(model: Model): Boolean = fileFor(model)?.length() == model.bytes

    private fun request(choice: AutomixBeatModel, force: Boolean) {
        synchronized(lock) {
            if (filesDir == null) return
            if (isPresent(beatModel(choice)) && isPresent(VOCALS)) {
                setState(choice, State.Ready)
                return
            }
            if (!force && failedAt != 0L && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_MS) return
            if (job?.isActive == true) {
                // One download at a time; the other choice queues behind it
                // rather than being dropped.
                if (choice !in queued && _states.value[choice] !is State.Downloading) queued.addLast(choice)
                return
            }
            job = scope.launch { fetchChoice(choice) }
        }
    }

    private fun fetchChoice(choice: AutomixBeatModel) {
        val missing = listOf(beatModel(choice), VOCALS).filterNot(::isPresent)
        val total = missing.sumOf { it.bytes }
        var done = 0L
        setState(choice, State.Downloading(0f))
        try {
            for (model in missing) {
                fetch(model) { read ->
                    setState(choice, State.Downloading(downloadFraction(done + read, total)))
                }
                done += model.bytes
            }
            synchronized(lock) { failedAt = 0L }
            setState(choice, State.Ready)
            refreshStates()
            Log.i(TAG, "Automix ${choice.name} model ready")
        } catch (e: Exception) {
            Log.w(TAG, "Automix model download failed", e)
            synchronized(lock) { failedAt = SystemClock.elapsedRealtime() }
            setState(choice, State.Failed)
        } finally {
            val next = synchronized(lock) {
                job = null
                queued.removeFirstOrNull()
            }
            if (next != null) request(next, force = true)
        }
    }

    private fun fetch(model: Model, progress: (Long) -> Unit) {
        var last: Exception? = null
        for (url in sources(model)) {
            try {
                fetchFrom(model, url, progress)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Fetching ${model.fileName} from $url failed", e)
                last = e
            }
        }
        throw last ?: IOException("No source for ${model.fileName}")
    }

    private fun fetchFrom(model: Model, url: String, progress: (Long) -> Unit) {
        val target = fileFor(model) ?: throw IOException("AutomixModels.install was never called")
        val part = File(target.parentFile, "${model.fileName}.part")
        val request = Request.Builder().url(url).build()
        Log.i(TAG, "Fetching $url")
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for ${model.fileName}")
            val body = response.body ?: throw IOException("Empty body for ${model.fileName}")
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            body.byteStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        read += n
                        if (read > model.bytes) throw IOException("${model.fileName} is larger than expected")
                        if (read - lastReport >= 256 * 1024) {
                            lastReport = read
                            progress(read)
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!model.matches(read, hash)) {
                part.delete()
                throw IOException("${model.fileName} failed verification ($read bytes, sha256 $hash)")
            }
        }
        if (!part.renameTo(target)) {
            part.delete()
            throw IOException("Could not move ${model.fileName} into place")
        }
        progress(model.bytes)
    }
}
