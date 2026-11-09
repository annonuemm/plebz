package com.edde746.plezy.mpv

import com.edde746.mpv.GpuVoPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plebz's routing rules on top of the mpv-android library ([PlebzDecodePolicy]). */
class PlebzDecodePolicyTest {
  private fun optionsFor(mode: String, display: Boolean, profile: Int?, p5Decoder: Boolean): GpuVoPolicy.DvDecoderOptions {
    val routing = PlebzDecodePolicy.dvRouting(mode, display, dvOutputAllowed = true)
    return GpuVoPolicy.dvDecoderOptions(routing.conversionMode, routing.displaySupportsDv, profile, nativeP5Decoder = p5Decoder)
  }

  /**
   * "Dolby Vision aus" reaches mpv as `dv-conversion-mode` `off`. Before it
   * was accepted, the write failed every playback with the switch on.
   */
  @Test
  fun `off is accepted and takes profiles 7 and 8 off the DV decoder on any display`() {
    assertTrue(PlebzDecodePolicy.isDvConversionMode("off"))
    for (display in listOf(false, true)) {
      for (p5Decoder in listOf(false, true)) {
        for (profile in listOf(null, 7, 8)) {
          assertEquals(
            "display=$display p5=$p5Decoder profile=$profile",
            GpuVoPolicy.DvDecoderOptions(dolbyVision = false, p7Mode = "strip"),
            optionsFor("off", display, profile, p5Decoder)
          )
          val routing = PlebzDecodePolicy.dvRouting("off", display, dvOutputAllowed = true)
          assertFalse(GpuVoPolicy.needsDvReshaping(profile, routing.conversionMode, nativeP5Decoder = p5Decoder, softwareDecode = false))
        }
      }
    }
  }

  @Test
  fun `off is not hevc_strip, which still hands P8 to the DV decoder`() {
    // The DV-capable chain is the one the switch exists for; there hevc_strip
    // would keep sending Dolby Vision.
    assertTrue(optionsFor("hevc_strip", display = true, profile = 8, p5Decoder = true).dolbyVision)
    assertFalse(optionsFor("off", display = true, profile = 8, p5Decoder = true).dolbyVision)
  }

  @Test
  fun `off still gives P5 a converting decoder or reshaping`() {
    // P5 has no base layer to fall back to - the same exception ExoPlayer
    // makes for the switch.
    for (display in listOf(false, true)) {
      assertTrue(optionsFor("off", display, profile = 5, p5Decoder = true).dolbyVision)
      val routing = PlebzDecodePolicy.dvRouting("off", display, dvOutputAllowed = true)
      assertTrue(GpuVoPolicy.needsDvReshaping(5, routing.conversionMode, nativeP5Decoder = false, softwareDecode = false))
    }
  }

  @Test
  fun `other modes pass through to the library unchanged`() {
    for (mode in GpuVoPolicy.DV_CONVERSION_MODES) {
      for (allowed in listOf(false, true)) {
        assertEquals(GpuVoPolicy.dvRouting(mode, true, allowed), PlebzDecodePolicy.dvRouting(mode, true, allowed))
      }
    }
    assertFalse(PlebzDecodePolicy.isDvConversionMode("bogus"))
  }

  @Test
  fun `a live channel the hardware showed no picture for opens in software whatever its codec`() {
    for (codec in listOf("h264", null)) {
      assertTrue(
        PlebzDecodePolicy.needsSoftwareDecode(codec, PlebzDecodePolicy.LIVE_DECODE_SOFTWARE, hardwareMpeg2 = true, byCodec = false)
      )
    }
  }

  @Test
  fun `a guarded live open sends MPEG-2 to software only without a hardware decoder`() {
    val guarded = PlebzDecodePolicy.LIVE_DECODE_GUARDED
    assertTrue(PlebzDecodePolicy.needsSoftwareDecode("mpeg2video", guarded, hardwareMpeg2 = false, byCodec = false))
    assertFalse(PlebzDecodePolicy.needsSoftwareDecode("mpeg2video", guarded, hardwareMpeg2 = true, byCodec = false))
    // A guarded open of anything else keeps trying hardware first.
    assertFalse(PlebzDecodePolicy.needsSoftwareDecode("h264", guarded, hardwareMpeg2 = false, byCodec = false))
  }

  @Test
  fun `without the live player's word the codec rule decides`() {
    val off = PlebzDecodePolicy.LIVE_DECODE_OFF
    assertFalse(PlebzDecodePolicy.needsSoftwareDecode("mpeg2video", off, hardwareMpeg2 = false, byCodec = false))
    assertTrue(PlebzDecodePolicy.needsSoftwareDecode("av1", off, hardwareMpeg2 = true, byCodec = true))
  }
}
