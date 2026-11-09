package com.edde746.plezy.mpv

import com.edde746.mpv.GpuVoPolicy
import com.edde746.mpv.MediaCodecQuery

/**
 * Plebz's own routing rules on top of the mpv-android library's
 * [com.edde746.mpv.GpuVoPolicy], which took over the app's routing helpers in
 * Plezy 2.26. Kept beside the library rather than patched into it, so the AAR
 * stays as upstream's mpv-build builds it.
 */
internal object PlebzDecodePolicy {
  /** `plebz-live-decode`: no word from the live player; the file is routed by codec alone. */
  const val LIVE_DECODE_OFF = "off"

  /** `plebz-live-decode`: a live open on a phone or tablet that tries hardware first. */
  const val LIVE_DECODE_GUARDED = "guarded"

  /** `plebz-live-decode`: a channel the hardware decoder showed no picture for. */
  const val LIVE_DECODE_SOFTWARE = "software"

  /**
   * Whether a hardware MPEG-2 decoder exists. Television chips carry one for
   * broadcast; many phone chips do not, and a satellite channel's SD picture
   * is still MPEG-2.
   */
  val hardwareMpeg2: Boolean by lazy { MediaCodecQuery.findHardwareDecoder("video/mpeg2") != null }

  /**
   * The live player's word for this one file ([liveDecode]) ahead of the
   * codec rule ([byCodec], the app's routing of the library's answer): a
   * phone's hardware decoder can take a broadcast stream and never show a
   * frame, so a channel that did once is opened in software from then on, and
   * MPEG-2 without a hardware decoder goes there at once on a guarded open.
   */
  fun needsSoftwareDecode(codec: String?, liveDecode: String, hardwareMpeg2: Boolean, byCodec: Boolean): Boolean = when {
    liveDecode == LIVE_DECODE_SOFTWARE -> true
    liveDecode == LIVE_DECODE_GUARDED && codec == "mpeg2video" && !hardwareMpeg2 -> true
    else -> byCodec
  }

  /**
   * `off` is the app's "Dolby Vision aus" switch, sent as a
   * `dv-conversion-mode` value: no Dolby Vision output. On mpv it is the
   * library's own "Dolby Vision output disabled" routing
   * ([com.edde746.mpv.GpuVoPolicy.dvRouting]): `auto` as it runs without a DV
   * display, so P8 and P7 decode as plain HEVC off their HDR10/HLG base
   * layer, and P5, which has no base layer, still gets a converting decoder
   * or reshaping. It is not `hevc_strip`, which keeps `dolby_vision=1` and
   * sends P8 to the DV decoder.
   */
  const val DV_OFF = "off"

  /** Whether [mode] is a `dv-conversion-mode` the mpv core accepts: the library's, plus [DV_OFF]. */
  fun isDvConversionMode(mode: String): Boolean = mode == DV_OFF || mode in GpuVoPolicy.DV_CONVERSION_MODES

  /** [GpuVoPolicy.dvRouting] with [DV_OFF] read as Dolby Vision output disabled. */
  fun dvRouting(conversionMode: String, displaySupportsDv: Boolean, dvOutputAllowed: Boolean): GpuVoPolicy.DvRouting =
    if (conversionMode == DV_OFF) {
      GpuVoPolicy.dvRouting("auto", displaySupportsDv, dvOutputAllowed = false)
    } else {
      GpuVoPolicy.dvRouting(conversionMode, displaySupportsDv, dvOutputAllowed)
    }
}
