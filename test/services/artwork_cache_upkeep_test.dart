import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:plezy/services/artwork_cache_upkeep.dart';

void main() {
  late DateTime now;
  late int trims;
  late bool trimSucceeds;

  ArtworkCacheUpkeep upkeep() => ArtworkCacheUpkeep.forTesting(
    trim: () async {
      trims++;
      return trimSucceeds;
    },
    now: () => now,
  );

  setUp(() {
    now = DateTime(2026, 11, 17, 8);
    trims = 0;
    trimSucceeds = true;
  });

  test('not before the interval since launch has passed', () async {
    final subject = upkeep();
    now = now.add(const Duration(hours: 11));
    await subject.trimIfDue();
    expect(trims, 0);
  });

  test('once due, trims and waits a full interval again', () async {
    final subject = upkeep();
    now = now.add(ArtworkCacheUpkeep.defaultEvery);
    await subject.trimIfDue();
    expect(trims, 1);

    now = now.add(const Duration(hours: 1));
    await subject.trimIfDue();
    expect(trims, 1);
  });

  test('a skipped trim (artwork loading) is tried again next time', () async {
    final subject = upkeep();
    now = now.add(ArtworkCacheUpkeep.defaultEvery);
    trimSucceeds = false;
    await subject.trimIfDue();
    trimSucceeds = true;
    await subject.trimIfDue();
    expect(trims, 2);
  });

  test('leaving the screen starts it; coming back does not', () async {
    final subject = upkeep();
    now = now.add(ArtworkCacheUpkeep.defaultEvery);
    subject.didChangeAppLifecycleState(AppLifecycleState.resumed);
    subject.didChangeAppLifecycleState(AppLifecycleState.inactive);
    await pumpEventQueue();
    expect(trims, 0);
    subject.didChangeAppLifecycleState(AppLifecycleState.hidden);
    await pumpEventQueue();
    expect(trims, 1);
  });
}
