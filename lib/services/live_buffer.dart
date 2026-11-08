import '../mpv/mpv.dart';
import '../utils/app_logger.dart';
import 'settings_service.dart';

// The live buffer (Plebz, "Live-Puffer").
//
// mpv plays a live channel as soon as its first frame is decoded, and after
// running dry it plays on once a second of stream has come in again. A
// provider whose stream arrives unevenly then stutters at every gap: nothing is
// held in hand to bridge it. With the buffer on, mpv waits until [LiveBufferSize.lead]
// of stream is read ahead — at the open, and again after running dry — and
// plays that much behind the channel from then on, so a short gap at the
// provider is played through. The price is a zap that takes that much longer.
//
// mpv only: ExoPlayer keeps its own load control. The properties are written
// before every live open and reset before every other one, as the player is
// reused across both.

/// The live buffer the settings ask for, or none where they cannot be read.
LiveBufferSize liveBufferSize([SettingsService? settings]) {
  final svc = settings ?? SettingsService.instanceOrNull;
  return svc == null ? LiveBufferSize.off : svc.read(PlebzPrefs.liveTvBuffer);
}

/// How much longer than usual a live open takes to its first moving picture:
/// what the guards watching a live open add to their patience, so a buffer
/// filling is not taken for a dead copy, a stuck decoder or a frozen stream.
Duration liveBufferLead([SettingsService? settings]) => liveBufferSize(settings).lead;

/// mpv's properties for [size]; [LiveBufferSize.off] is mpv's own default.
Map<String, String> liveBufferProperties(LiveBufferSize size) {
  if (size == LiveBufferSize.off) return const {'cache-pause-initial': 'no', 'cache-pause-wait': '1'};
  return {'cache-pause-initial': 'yes', 'cache-pause-wait': size.lead.inSeconds.toString()};
}

/// Writes the live buffer before a live open, or mpv's defaults before any
/// other open ([live] false). A refusal leaves mpv as it was; the stream
/// opens either way.
Future<void> applyLiveBuffer(Player player, {required bool live, SettingsService? settings}) async {
  final size = live ? liveBufferSize(settings) : LiveBufferSize.off;
  try {
    for (final entry in liveBufferProperties(size).entries) {
      await player.setProperty(entry.key, entry.value);
    }
  } catch (e) {
    appLogger.d('Live buffer not applied', error: e);
  }
}
