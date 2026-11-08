import 'package:flutter_test/flutter_test.dart';
import 'package:plezy/mpv/mpv.dart';
import 'package:plezy/services/live_buffer.dart';
import 'package:plezy/services/settings_service.dart';

import '../test_helpers/prefs.dart';

class _RecordingPlayer implements Player {
  _RecordingPlayer({this.refuse = false});

  final bool refuse;
  final Map<String, String> written = {};

  @override
  Future<void> setProperty(String name, String value) async {
    if (refuse) throw StateError('property refused');
    written[name] = value;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

void main() {
  setUp(resetSharedPreferencesForTest);

  test('off by default: mpv plays at the first frame and goes on after a second', () async {
    final settings = await SettingsService.getInstance();
    final player = _RecordingPlayer();

    await applyLiveBuffer(player, live: true, settings: settings);

    expect(player.written, {'cache-pause-initial': 'no', 'cache-pause-wait': '1'});
    expect(liveBufferLead(settings), Duration.zero);
  });

  test('a chosen buffer is waited for at the open and after running dry', () async {
    final settings = await SettingsService.getInstance();
    await settings.write(PlebzPrefs.liveTvBuffer, LiveBufferSize.medium);
    final player = _RecordingPlayer();

    await applyLiveBuffer(player, live: true, settings: settings);

    expect(player.written, {'cache-pause-initial': 'yes', 'cache-pause-wait': '4'});
    expect(liveBufferLead(settings), const Duration(seconds: 4));
  });

  test('anything that is not live gets mpv\'s defaults back', () async {
    final settings = await SettingsService.getInstance();
    await settings.write(PlebzPrefs.liveTvBuffer, LiveBufferSize.large);
    final player = _RecordingPlayer();

    await applyLiveBuffer(player, live: false, settings: settings);

    expect(player.written, {'cache-pause-initial': 'no', 'cache-pause-wait': '1'});
  });

  test('each size names its own wait', () {
    expect(liveBufferProperties(LiveBufferSize.small)['cache-pause-wait'], '2');
    expect(liveBufferProperties(LiveBufferSize.large)['cache-pause-wait'], '8');
  });

  test('a player that refuses the properties still opens', () async {
    final settings = await SettingsService.getInstance();
    await settings.write(PlebzPrefs.liveTvBuffer, LiveBufferSize.small);

    await expectLater(applyLiveBuffer(_RecordingPlayer(refuse: true), live: true, settings: settings), completes);
  });
}
