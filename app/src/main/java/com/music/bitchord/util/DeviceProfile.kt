package com.music.bitchord.util

import android.app.ActivityManager
import android.content.Context
import com.music.bitchord.BuildConfig

/**
 * What this install is running on, for the handful of places that can do less
 * work on a weak device.
 *
 * Two things are deliberately separate here:
 *  - [isTv] says which app this is, from the same build flag the update checker
 *    uses for its asset names.
 *  - [lowRam] is only ever true in the TV app. The phone app's behaviour is not
 *    part of this pass, so the phone answers false however little memory it has.
 *
 * [init] runs once from [com.music.bitchord.BitChordApplication.onCreate]; a
 * reading taken before that is false, which is the same answer a healthy device
 * gives and therefore the safe one.
 */
object DeviceProfile {

    /** Total memory below this counts as a weak device: 2 GB, in bytes. */
    private const val LOW_RAM_TOTAL_BYTES = 2L * 1024 * 1024 * 1024

    /** True in the TV app. */
    val isTv: Boolean by lazy {
        BuildConfig.UPDATE_APK_PREFIX.startsWith("BeatifyTV", ignoreCase = true)
    }

    @Volatile
    private var detected: Boolean? = null

    /** True only on a low-RAM device running the TV app. */
    val lowRam: Boolean
        get() = detected ?: false

    fun init(context: Context) {
        if (detected != null) return
        detected = isTv && detect(context)
    }

    /**
     * [ActivityManager.isLowRamDevice] is the system's own answer and is used
     * first; the total-memory floor catches the sets that do not set the flag
     * but still ship 1.5 GB, which is most of the cheap ones.
     */
    private fun detect(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        if (am.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem in 1 until LOW_RAM_TOTAL_BYTES
    }
}
