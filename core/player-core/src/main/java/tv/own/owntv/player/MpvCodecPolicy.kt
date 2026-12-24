package tv.own.owntv.player

import java.util.Locale

internal object MpvCodecPolicy {

    /** Image-based subtitle codecs. They carry no text, so the app-drawn (direct render) overlay can't show
     *  them on mpv's direct path. On VOD we hand playback to ExoPlayer, which renders them on its own layer. */
    val BITMAP_SUB_CODECS = setOf(
        "hdmv_pgs_subtitle", "pgssub", "dvd_subtitle", "dvdsub", "vobsub", "dvb_subtitle", "dvbsub", "xsub",
    )

    // The decoder list is fixed for the life of the process, and building it is an IPC to the
    // media service that the Exo codec gate and the rescue ladder used to repeat on every load.
    // Only a successful answer is kept, so a query that threw once is simply asked again.
    @Volatile private var codecInfos: Array<android.media.MediaCodecInfo>? = null

    fun regularCodecInfos(): Array<android.media.MediaCodecInfo> = codecInfos
        ?: android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
            .also { codecInfos = it }

    /**
     * mpv `hwdec-codecs`: mpv's own default list plus `mpeg2video` and `mpeg4`. mpv leaves those two
     * out for desktop-GPU reasons that don't apply to a TV's VPU, which decodes both without effort —
     * without them an SD MPEG-2 channel or an Xvid film decoded in software, which the direct surface
     * can't show, and sat through three retries before the ladder reached a working rung. A SoC whose
     * MPEG-2 decoder is broken still falls to software through that same ladder.
     */
    const val HWDEC_CODECS = "h264,vc1,hevc,vp8,vp9,av1,prores,prores_raw,ffv1,dpx,apv,mpeg2video,mpeg4"

    /**
     * Whether [HWDEC_CODECS] lets mpv hardware-decode [videoCodec] (mpv's `video-codec`). Null when
     * unknown. A definite false means the direct path cannot engage however often it is retried.
     */
    fun hwdecCovers(videoCodec: String?): Boolean? {
        val name = ffmpegCodecName(videoCodec) ?: return null
        return name in HWDEC_CODECS.split(',')
    }

    /**
     * FFmpeg's short codec name from mpv's `video-codec`. Older mpv put the short name first
     * ("mpeg4 (MPEG-4 part 2)"); current mpv gives only FFmpeg's long description ("H.264 / AVC / …"),
     * which read as "h.264" made every H.264 stream look unsupported. A long description this
     * table does not know is null — unknown, never a definite no.
     */
    fun ffmpegCodecName(videoCodec: String?): String? {
        val text = videoCodec?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val first = text.substringBefore(' ')
        if (first.matches(Regex("[a-z0-9_]+"))) return first
        val desc = text.lowercase()
        return when {
            desc.startsWith("h.264") -> "h264"
            desc.startsWith("h.265") || desc.startsWith("hevc") -> "hevc"
            desc == "mpeg-2 video" -> "mpeg2video"
            desc == "mpeg-4 part 2" -> "mpeg4"
            desc == "smpte vc-1" -> "vc1"
            desc == "google vp9" -> "vp9"
            desc == "on2 vp8" -> "vp8"
            desc == "alliance for open media av1" -> "av1"
            else -> null
        }
    }

    /** Frame rates a broadcast can plausibly be; a measurement is only trusted when it lands on one. */
    val STANDARD_FPS = floatArrayOf(23.976f, 24f, 25f, 29.97f, 30f, 50f, 59.94f, 60f)

    // The app renders with mpv's direct decoder-to-surface output (vo=mediacodec_embed) — the same
    // zero-copy pipeline YouTube/Netflix use, and the right one for TV hardware. mpv's GL renderer is
    // kept ONLY as the automatic software-decode rescue (hwdec=no): the direct surface can't display
    // software-decoded frames, so those go through vo=gpu. The Android emulator's *translated* GL is
    // broken and hard-crashes the process, so on emulators we never attempt the GL rescue — we show a
    // clean "can't decode" error instead. Real TVs (incl. Fire TV) run the GL rescue fine.
    val glUnsupported: Boolean by lazy { isProbablyEmulator() }

    fun isProbablyEmulator(): Boolean {
        val fp = android.os.Build.FINGERPRINT
        val model = android.os.Build.MODEL
        return fp.startsWith("generic") || fp.startsWith("unknown") ||
            fp.contains("emulator", true) || fp.contains("/sdk_") ||
            model.contains("google_sdk") || model.contains("Emulator") ||
            model.contains("Android SDK built for") ||
            android.os.Build.MANUFACTURER.contains("Genymotion") ||
            android.os.Build.HARDWARE.contains("goldfish") || android.os.Build.HARDWARE.contains("ranchu") ||
            android.os.Build.PRODUCT.contains("sdk") || android.os.Build.PRODUCT.contains("emulator") ||
            android.os.Build.PRODUCT.contains("simulator")
    }

    // Image subtitles (PGS/VOBSUB/DVB) used to drop the whole player into GL compositing (vo=gpu +
    // hwdec=mediacodec-copy) to draw them — which copies every 4K HDR frame and made playback unwatchable
    // on TV-class hardware. That fallback is GONE: video now ALWAYS stays on the direct path, and image
    // subs on a VOD are handled by handing playback to ExoPlayer (see [handoffToExo]) instead.
    // ...with one exception, [ItemState.forceCopyThisLoad]: the copy rescue rung, reached after the direct
    // path has failed to produce a frame.
    fun targetHwdec(hwDecodingActive: Boolean, forceCopy: Boolean): String = when {
        !hwDecodingActive -> "no"
        forceCopy -> "mediacodec-copy"
        else -> "mediacodec"
    }

    fun targetVo(hwDecodingActive: Boolean, forceCopy: Boolean): String =
        if (hwDecodingActive && !forceCopy) "mediacodec_embed" else "gpu"

    /** Semantic media details for the playback error renderer. */
    fun mediaSpec(
        videoCodec: String?,
        widthPx: Int,
        heightPx: Int,
        hwdec: String?,
        directRender: Boolean,
    ): MediaSpec? {
        val codec = videoCodec?.uppercase()
        val resolution = if (widthPx > 0 && heightPx > 0) "${widthPx}x${heightPx}" else null
        val decoder = hwdec?.let {
            when {
                it.contains("mediacodec", ignoreCase = true) -> DecoderSpec.Hardware(direct = directRender)
                it == "no" -> DecoderSpec.Software(gpu = !directRender)
                else -> DecoderSpec.Named(it, hardware = true, direct = directRender)
            }
        }
        return MediaSpec(codec = codec, resolution = resolution, decoder = decoder)
            .takeIf { it.codec != null || it.resolution != null || it.decoder != null }
    }

    fun aspectLabel(w: Int, h: Int): String? {
        if (w <= 0 || h <= 0) return null
        val r = w.toFloat() / h
        return when {
            r in 1.72f..1.82f -> "16:9"
            r in 1.28f..1.40f -> "4:3"
            r >= 2.15f -> "21:9"
            r in 1.55f..1.66f -> "16:10"
            else -> "%.2f:1".format(Locale.ROOT, r)
        }
    }

    /** Map an mpv/FFmpeg video codec name to the Android MIME used to look up a device decoder. */
    fun videoMimeFor(codec: String): String? = codec.lowercase().let { c ->
        when {
            c.startsWith("h264") || c.startsWith("avc") -> "video/avc"
            c.startsWith("hevc") || c.startsWith("h265") -> "video/hevc"
            c.startsWith("av1") -> "video/av01"
            c.startsWith("vp9") -> "video/x-vnd.on2.vp9"
            c.startsWith("vp8") -> "video/x-vnd.on2.vp8"
            c.startsWith("mpeg2") -> "video/mpeg2"
            c.startsWith("mpeg4") -> "video/mp4v-es"
            c.startsWith("vc1") || c.startsWith("vc-1") -> "video/wvc1"
            else -> null
        }
    }

    /**
     * Does this TV have a HARDWARE decoder that covers [mime] at [w]×[h]?
     *
     * Many TV SoCs advertise 4K for HEVC/VP9/AV1 only and cap AVC at 1920×1080 — a queryable fact that
     * used to surface as a wrong error message ("ask your provider to re-encode"). `null` = unknown
     * (no codec name yet, or the query threw); only a definite `false` is acted on.
     */
    fun hardwareCanDecode(mime: String, w: Int, h: Int): Boolean? = runCatching {
        if (w <= 0 || h <= 0) return null
        for (info in regularCodecInfos()) {
            if (info.isEncoder) continue
            if (!info.supportedTypes.any { it.equals(mime, ignoreCase = true) }) continue
            val isHw = if (android.os.Build.VERSION.SDK_INT >= 29) {
                info.isHardwareAccelerated
            } else {
                // Pre-29 has no query; the two Google software decoder prefixes are the reliable tell.
                !info.name.startsWith("OMX.google", true) && !info.name.startsWith("c2.android", true)
            }
            if (!isHw) continue
            val caps = info.getCapabilitiesForType(mime).videoCapabilities ?: continue
            if (caps.isSizeSupported(w, h)) return true
        }
        // Either no hardware decoder for this format at all, or none of them covers this size — both
        // mean the same thing to the ladder: the direct path can't win here.
        false
    }.getOrNull()
}
