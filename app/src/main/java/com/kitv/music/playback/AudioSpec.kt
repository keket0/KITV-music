package com.kitv.music.playback

/**
 * Result of reading a played URL's file-header to recover the *actual* codec parameters.
 *
 * Spec docs/audio-quality-spec-android-tv.md §5: backends silently downgrade — script
 * claims hires but file is 16/44.1 FLAC, or claims FLAC but bytes are MP3. We probe the
 * first 64 KB and surface the real numbers so badge logic can clamp the claimed tier down.
 *
 * @property codec         "FLAC" / "MP3" / "Vorbis" / "Opus" / "AAC"
 * @property sampleRate    Hz from STREAMINFO (FLAC) / MPEG header (MP3) / Vorbis ID header /
 *                         OpusHead / ADTS frame / mp4a sample entry (M4A)
 * @property bitsPerSample 16 / 24 — FLAC only
 * @property bitrateKbps   constant bitrate from MPEG frame header (MP3) / Vorbis nominal
 *                         bitrate / ADTS frame length / M4A esds avgBitrate; null when the
 *                         container carries no bitrate (Opus, M4A without esds)
 */
data class AudioSpec(
    val codec: String,
    val sampleRate: Int,
    val bitsPerSample: Int? = null,
    val bitrateKbps: Int? = null,
) {
    /**
     * Display text: "FLAC 24bit/192kHz" / "FLAC 16bit/44.1kHz" / "MP3 320kbps" /
     * "Vorbis 192kbps" / "Opus 48kHz" / "AAC 256kbps".
     * kHz integer when whole, else 1 decimal (per spec §5.3).
     */
    val displayText: String
        get() = when (codec) {
            "FLAC" -> {
                val khz = sampleRate / 1000.0
                val khzStr = if (sampleRate % 1000 == 0) khz.toInt().toString() else "%.1f".format(khz)
                val bits = bitsPerSample?.let { "${it}bit/" } ?: ""
                "FLAC $bits${khzStr}kHz"
            }
            "MP3" -> bitrateKbps?.let { "MP3 ${it}kbps" } ?: "MP3"
            "Vorbis" -> bitrateKbps?.let { "Vorbis ${it}kbps" } ?: "Vorbis ${khzStr()}"
            "Opus" -> "Opus ${khzStr()}"
            "AAC" -> bitrateKbps?.let { "AAC ${it}kbps" } ?: "AAC ${khzStr()}"
            else -> codec
        }

    private fun khzStr(): String {
        val khz = sampleRate / 1000.0
        return if (sampleRate % 1000 == 0) "${khz.toInt()}kHz" else "%.1fkHz".format(khz)
    }
}
