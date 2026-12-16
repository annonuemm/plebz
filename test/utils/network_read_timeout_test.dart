import 'package:flutter_test/flutter_test.dart';
import 'package:plezy/utils/network_read_timeout.dart';

void main() {
  group('mpvNetworkTimeoutSeconds', () {
    test('direct play over the network reconnects well before a mid-tier cache drains', () {
      expect(mpvNetworkTimeoutSeconds(isNetworkVod: true, isTranscoding: false), 15);
      // 64 MiB of forward cache at 10 Mbps lasts about 53 s; the timeout has
      // to leave most of it, which mpv's 60 s default did not.
      const cacheSecondsAt10Mbps = 64 * 1024 * 1024 * 8 / 10e6;
      expect(directPlayNetworkTimeoutSeconds, lessThan(cacheSecondsAt10Mbps / 2));
    });

    test('transcode keeps its segment bound', () {
      expect(mpvNetworkTimeoutSeconds(isNetworkVod: true, isTranscoding: true), 20);
    });

    test('anything else gets mpv default back', () {
      expect(mpvNetworkTimeoutSeconds(isNetworkVod: false, isTranscoding: false), 60);
      expect(mpvNetworkTimeoutSeconds(isNetworkVod: false, isTranscoding: true), 60);
    });
  });
}
