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
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
 *
 * Auto-fetch is deliberately conservative: a missing selected model is only
 * fetched on its own when no fallback model is on disk, and never after the
 * listener deleted it ([delete] suppresses it until they explicitly download
 * or re-select it). Otherwise deleting the selected model to free space
 * would be undone by the next analysis pass, and a working fallback would
 * trigger an 83 MB download nobody asked for.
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
     * Whether a missing selected beat model should be fetched at all.
     *
     * Explicit asks (Settings Download, re-selecting the model) always fetch.
     * Automatic asks fetch only when nothing else can stand in — no fallback
     * on disk — and the listener has not deleted this model. Pure, so the
     * delete-then-redownload loop stays testable.
     */
    internal fun shouldFetchBeat(
        selectedPresent: Boolean,
        fallbackPresent: Boolean,
        suppressed: Boolean,
        explicit: Boolean,
    ): Boolean = !selectedPresent && (explicit || (!fallbackPresent && !suppressed))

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
     * The Pro weights are not kept in the repository (83 MB), so for Pro the
     * published Hugging Face conversion is tried first and the repository
     * paths are only fallbacks — trying them first cost two guaranteed 404s
     * before every Pro download.
     *
     * A copy is only kept if it matches the size and SHA-256 below, so new
     * weights need a new app version. On disk they keep the plain names.
     */
    private const val RAW_BASE = "https://raw.githubusercontent.com/unitymayank/Beatify"
    private const val ASSET_DIR = "app/src/main/assets"

    internal fun sources(model: Model): List<String> = buildList {
        if (model.fileName == BeatTracker.PRO_MODEL_ASSET) {
            add("https://huggingface.co/Chokkov/beat-this-onnx/resolve/main/${model.fileName}")
        }
        add("$RAW_BASE/v${BuildConfig.VERSION_NAME}/$ASSET_DIR/${model.fileName}")
        add("$RAW_BASE/main/$ASSET_DIR/${model.fileName}")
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
     *
     * Runtime requirement: this graph additionally needs the operators in
     * [PRO_RUNTIME_OPS] in the trimmed Android ONNX Runtime AAR. They are
     * listed in `native/onnxruntime/required_operators.config`, but the AAR
     * itself must be rebuilt with `native/onnxruntime/build.sh` (NDK, cmake,
     * ninja and an ONNX Runtime clone) for them to actually be compiled in.
     * Until that rebuild ships, opening Pro may fail at session creation;
     * [BeatTracker] then falls back to the Standard model, so the Pro choice
     * is kept rather than removed — it starts working the moment a rebuilt
     * runtime lands, and analysis never breaks in the meantime.
     */
    val BEAT_PRO = Model(
        BeatTracker.PRO_MODEL_ASSET,
        83_162_700,
        "a7e2c68b27f9db6a73416017f784ea8551a01373f4955a98db018827760c4a14",
    )

    /** Operators the Pro graph needs beyond the Standard graph's; see [BEAT_PRO]. */
    val PRO_RUNTIME_OPS = listOf("ConstantOfShape", "Equal", "Where")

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

    private fun choiceFor(model: Model): AutomixBeatModel =
        if (model == BEAT_PRO) AutomixBeatModel.PRO else AutomixBeatModel.STANDARD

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
        // Guarded: progress callbacks, refreshes and claims race on the map,
        // and an unguarded read-modify-write can resurrect a stale row.
        // synchronized is reentrant, so callers already holding [lock] are fine.
        synchronized(lock) {
            _states.value = _states.value + (choice to state)
        }
    }

    private const val TAG = "AutomixModels"

    /** After a failed fetch, how long an analysis pass waits before trying again on its own. */
    private const val RETRY_AFTER_MS = 2 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    @Volatile private var filesDir: File? = null
    private var job: Job? = null

    private data class QueuedRequest(
        val choice: AutomixBeatModel,
        val explicit: Boolean,
        val generation: Int,
    )

    private val queued = ArrayDeque<QueuedRequest>()

    /** Choices the listener deleted: never auto-fetched again until explicitly asked for. */
    private val suppressed = mutableSetOf<AutomixBeatModel>()

    /** Choices explicitly asked for (download / re-select) but not yet on disk. */
    private val explicitWanted = mutableSetOf<AutomixBeatModel>()

    /** Bumped by [delete] so a queued or in-flight fetch for that choice cannot resurrect it. */
    private val generations = mutableMapOf<AutomixBeatModel, Int>()

    private fun generation(choice: AutomixBeatModel): Int = generations[choice] ?: 0

    /** File identities (`name|size|mtime`) already hash-verified good, and ones being checked. */
    private val verifiedOk = mutableSetOf<String>()
    private val verifying = mutableSetOf<String>()

    private var failedAt = 0L

    /**
     * Called once at launch. Settles whether the models are already here and,
     * whenever Automix is (or becomes) on without them, starts fetching them —
     * subject to [shouldFetchBeat], so a deleted model or a working fallback
     * does not trigger a download nobody asked for.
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
                // recent failure does not hold this attempt back. It is still
                // not an explicit model download: suppression and the
                // fallback rule in [shouldFetchBeat] apply.
                if (on) request(AppSettings.automixBeatModel.value, force = true)
            }
        }
        scope.launch {
            var previous: AutomixBeatModel? = null
            AppSettings.automixBeatModel.collect { choice ->
                val changed = previous != null && previous != choice
                previous = choice
                // Only an actual change is the listener picking a model; the
                // collector's first emission is just the stored value and
                // must not count as asking for a download. Picking one while
                // Automix is off records the explicit want, so turning
                // Automix on later fetches it even with a fallback present.
                if (changed) {
                    synchronized(lock) {
                        suppressed.remove(choice)
                        explicitWanted.add(choice)
                    }
                    if (AppSettings.smartFadeEnabled.value) {
                        request(choice, force = true, explicit = true)
                    }
                }
            }
        }
    }

    /**
     * The path of [model] on disk, for a tracker about to open it.
     *
     * Throws [FileNotFoundException] while it is not there — the trackers treat
     * that like any unreadable model and produce nothing — and makes sure a
     * fetch is under way so a later pass finds it. For the vocal model that
     * fetch is vocals-only when the beat model is suppressed or covered by a
     * fallback; see [shouldFetchBeat].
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
     * the selected model is being fetched when [shouldFetchBeat] allows it —
     * with a fallback on disk, or after the listener deleted the selected
     * model, this fetches nothing and the fallback (or plain crossfades)
     * simply carries on.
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
    fun download(choice: AutomixBeatModel) = request(choice, force = true, explicit = true)

    /**
     * Settings' Delete for one choice: removes that beat model (and any
     * half-finished download) to free the space. The shared vocal model and
     * the other beat model stay. Refused while that model is downloading.
     *
     * The deletion sticks: the choice is suppressed from auto-fetch (and its
     * generation bumped, so a queued fetch cannot resurrect it) until the
     * listener explicitly downloads or re-selects it. That holds whether or
     * not a fallback is on disk and whether or not Automix stays on — the
     * caller no longer has to turn Automix off to stop the model coming
     * straight back.
     */
    fun delete(choice: AutomixBeatModel): Boolean {
        synchronized(lock) {
            if (_states.value[choice] is State.Downloading) return false
            suppressed.add(choice)
            explicitWanted.remove(choice)
            generations[choice] = generation(choice) + 1
            queued.removeAll { it.choice == choice }
            val model = beatModel(choice)
            fileFor(model)?.let { file ->
                file.delete()
                File(file.parentFile, "${model.fileName}.part").delete()
            }
            failedAt = 0L
            setState(choice, State.Missing)
        }
        refreshStates()
        Log.i(TAG, "Automix ${choice.name} model deleted")
        return true
    }

    /**
     * A tracker could not open, run, or get a usable grid from the model at
     * [path]. [isPresent] only checks size, so a same-size corrupt copy
     * (spliced download, bit rot) would otherwise be served forever. Verify
     * the hash once per file identity: a good copy is remembered and left
     * alone (the failure was transient or the track simply had no beats),
     * a bad copy is deleted and explicitly refetched.
     */
    fun onModelFailure(path: String) {
        val model = listOf(BEAT_STANDARD, BEAT_PRO, VOCALS)
            .firstOrNull { it.fileName == File(path).name } ?: return
        val file = fileFor(model) ?: return
        // Missing or short copies are the normal fetch paths' problem.
        if (file.length() != model.bytes) return
        val key = "${model.fileName}|${file.length()}|${file.lastModified()}"
        synchronized(lock) {
            if (key in verifiedOk || !verifying.add(key)) return
        }
        scope.launch {
            try {
                val hash = sha256(file)
                if (model.matches(file.length(), hash)) {
                    synchronized(lock) { verifiedOk.add(key) }
                    Log.i(TAG, "${model.fileName} verified good after a tracker failure; keeping it")
                    return@launch
                }
                // The file may have been replaced while hashing; only delete
                // the exact copy that failed verification.
                val currentKey = "${model.fileName}|${file.length()}|${file.lastModified()}"
                if (currentKey != key) return@launch
                Log.w(TAG, "${model.fileName} is corrupt (same size, wrong hash); deleting and refetching")
                synchronized(lock) {
                    verifiedOk.remove(key)
                    if (model != VOCALS) {
                        val choice = choiceFor(model)
                        suppressed.remove(choice)
                        explicitWanted.add(choice)
                    }
                }
                file.delete()
                File(file.parentFile, "${model.fileName}.part").delete()
                if (model == VOCALS) {
                    request(AppSettings.automixBeatModel.value, force = true)
                } else {
                    request(choiceFor(model), force = true, explicit = true)
                }
                refreshStates()
            } catch (e: Exception) {
                Log.w(TAG, "Verifying ${model.fileName} after a tracker failure failed", e)
            } finally {
                synchronized(lock) { verifying.remove(key) }
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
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
     * gets fetched again. A same-size corrupt copy is caught on the failure
     * path instead — see [onModelFailure] — rather than hashing tens of
     * megabytes on every analysis pass.
     */
    private fun isPresent(model: Model): Boolean = fileFor(model)?.length() == model.bytes

    private fun request(choice: AutomixBeatModel, force: Boolean, explicit: Boolean = false) {
        synchronized(lock) { requestLocked(choice, force, explicit) }
    }

    /** [request] with [lock] already held, so claiming a download is atomic. */
    private fun requestLocked(choice: AutomixBeatModel, force: Boolean, explicit: Boolean) {
        if (filesDir == null) return
        if (explicit) {
            suppressed.remove(choice)
            explicitWanted.add(choice)
        }
        val beatPresent = isPresent(beatModel(choice))
        val vocalsPresent = isPresent(VOCALS)
        if (beatPresent && vocalsPresent) {
            suppressed.remove(choice)
            explicitWanted.remove(choice)
            setState(choice, State.Ready)
            return
        }
        val wantBeat = shouldFetchBeat(
            selectedPresent = beatPresent,
            fallbackPresent = isPresent(beatModel(choice.other)),
            suppressed = choice in suppressed,
            explicit = explicit || choice in explicitWanted,
        )
        // Nothing this request is allowed to fetch: the beat model is
        // suppressed or covered by a fallback, and vocals are already here.
        if (!wantBeat && vocalsPresent) return
        if (!force && failedAt != 0L && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_MS) return
        if (job?.isActive == true) {
            // One download at a time; the other choice queues behind it
            // rather than being dropped. An explicit ask upgrades a queued
            // automatic one instead of queueing a second copy.
            val existing = queued.indexOfFirst { it.choice == choice }
            when {
                existing >= 0 && explicit && !queued[existing].explicit ->
                    queued[existing] = queued[existing].copy(explicit = true)
                existing < 0 && _states.value[choice] !is State.Downloading ->
                    queued.addLast(QueuedRequest(choice, explicit, generation(choice)))
            }
            return
        }
        // Claim the Downloading state inside the lock, before the job starts:
        // a delete racing the launch must see the claim and be refused,
        // not slip in between and have its file recreated under it.
        setState(choice, State.Downloading(0f))
        val gen = generation(choice)
        job = scope.launch { fetchChoice(choice, wantBeat, gen) }
    }

    private fun fetchChoice(choice: AutomixBeatModel, wantBeat: Boolean, gen: Int) {
        val missing = buildList {
            if (wantBeat) add(beatModel(choice))
            add(VOCALS)
        }.filterNot(::isPresent)
        val total = missing.sumOf { it.bytes }
        var done = 0L
        setState(choice, State.Downloading(0f))
        try {
            for (model in missing) {
                if (synchronized(lock) { generation(choice) } != gen) {
                    // Deleted while fetching (delete is normally refused
                    // mid-download; this is the generation guard behind it).
                    // Do not resurrect the model.
                    setState(choice, State.Missing)
                    return
                }
                fetch(model) { read ->
                    setState(choice, State.Downloading(downloadFraction(done + read, total)))
                }
                done += model.bytes
            }
            if (synchronized(lock) { generation(choice) } != gen) {
                if (wantBeat) fileFor(beatModel(choice))?.delete()
                setState(choice, State.Missing)
                return
            }
            synchronized(lock) {
                failedAt = 0L
                if (isPresent(beatModel(choice))) explicitWanted.remove(choice)
            }
            // A vocals-only fetch (beat suppressed or fallback-covered) does
            // not make this choice Ready.
            val ready = isPresent(beatModel(choice)) && isPresent(VOCALS)
            setState(choice, if (ready) State.Ready else State.Missing)
            refreshStates()
            Log.i(TAG, "Automix ${choice.name} model ${if (ready) "ready" else "vocals fetched"}")
        } catch (e: Exception) {
            Log.w(TAG, "Automix model download failed", e)
            synchronized(lock) { failedAt = SystemClock.elapsedRealtime() }
            if (synchronized(lock) { generation(choice) } == gen) {
                setState(choice, State.Failed)
            } else {
                setState(choice, State.Missing)
            }
        } finally {
            // Dequeue and claim the next download under the same lock hold,
            // so no request or delete can slip between this job ending and
            // the next one being claimed. Stale generations are skipped.
            synchronized(lock) {
                job = null
                while (true) {
                    val next = queued.removeFirstOrNull() ?: break
                    if (next.generation != generation(next.choice)) continue
                    requestLocked(next.choice, force = true, explicit = next.explicit)
                    break
                }
            }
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
        // Every source failed: do not leave a partial file behind to be
        // mistaken for progress or to waste the space delete was freeing.
        fileFor(model)?.let { File(it.parentFile, "${model.fileName}.part").delete() }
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
                val output = FileOutputStream(part)
                output.use {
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
                    // Flush to storage before the rename, so a crash cannot
                    // leave a right-sized file of unwritten pages in place —
                    // exactly the same-size corruption isPresent cannot see.
                    output.fd.sync()
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!model.matches(read, hash)) {
                part.delete()
                throw IOException("${model.fileName} failed verification ($read bytes, sha256 $hash)")
            }
        }
        // Atomic replace where the filesystem allows it: a crash mid-move
        // leaves either the old copy or the new one, never a torn file, and
        // a wrong-size or corrupt existing copy is replaced rather than
        // making renameTo fail because the target exists.
        try {
            try {
                Files.move(
                    part.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: IOException) {
            part.delete()
            throw IOException("Could not move ${model.fileName} into place", e)
        }
        progress(model.bytes)
    }
}
