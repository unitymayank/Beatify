package com.music.bitchord.data.settings

/**
 * Which Beat This! final0 weights Automix analyses with.
 *
 * Both are the same checkpoint; they differ only in precision, so the choice
 * is download size and inference cost against whatever the int8 quantization
 * loses. Neither ships in the APK — each is an optional download from
 * Settings (see AutomixModels on Android), and the one not selected stays
 * available as a fallback while it is on disk.
 */
enum class AutomixBeatModel {
    /** final0 with int8-quantized MatMuls, about 23 MB. The original model. */
    STANDARD,

    /** final0 at full float precision, about 83 MB. */
    PRO,
    ;

    /** The other model, for fallback when this one is missing or fails. */
    val other: AutomixBeatModel get() = if (this == STANDARD) PRO else STANDARD
}
