/// mpv's documented default `network-timeout`, written back for opens that
/// aren't network VOD so a reused player never carries one item's value into
/// the next open.
const mpvDefaultNetworkTimeoutSeconds = 60;

/// Transcode (HLS) segment reads: above the segment-serve latency of a
/// struggling transcode (#1859). Reads that deliver any bytes reset the clock.
const transcodeNetworkTimeoutSeconds = 20;

/// Direct play over the network. ffmpeg only notices a connection that hangs
/// without closing when a read has waited this long; until then the forward
/// cache drains. A 10 Mbps remote direct play on a mid-tier box holds about
/// 55 s of cache (64 MiB), so mpv's 60 s default let the cache run dry first
/// and the picture froze for the last seconds before the reconnect. 15 s
/// reconnects with most of the cache still left, and stays above the short
/// read stalls a busy server or a spinning-up disk produce. A false trip is a
/// Range-resumed reconnect at the same byte, not an error.
const directPlayNetworkTimeoutSeconds = 15;

/// mpv `network-timeout` in seconds for an open.
int mpvNetworkTimeoutSeconds({required bool isNetworkVod, required bool isTranscoding}) {
  if (!isNetworkVod) return mpvDefaultNetworkTimeoutSeconds;
  return isTranscoding ? transcodeNetworkTimeoutSeconds : directPlayNetworkTimeoutSeconds;
}
