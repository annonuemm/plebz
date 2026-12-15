import 'dart:async';

import 'package:flutter/widgets.dart';

import '../utils/app_logger.dart';
import 'image_cache_service.dart';

/// Plebz: trims the artwork cache while the app runs, not only at launch.
///
/// The cache drops entries past their age and beyond its size only when it
/// opens its store, which happens once per process, and on a TV box the
/// process lives for days: the artwork folder kept growing (~700 MB seen).
/// When the app leaves the screen (Home, standby) and the last trim is at
/// least [every] ago, the store is reopened, which runs that trim again —
/// off screen, so nothing the viewer looks at waits for it.
class ArtworkCacheUpkeep with WidgetsBindingObserver {
  ArtworkCacheUpkeep._({required this._trim, required this._now, required this.every}) : _lastTrim = _now();

  static ArtworkCacheUpkeep? _instance;

  static const Duration defaultEvery = Duration(hours: 12);

  /// Starts watching the app's lifecycle. The store's own trim at launch
  /// counts as the first.
  static void start() {
    if (_instance != null) return;
    final upkeep = _instance = ArtworkCacheUpkeep._(
      trim: PlexImageCacheManager.instance.trimStore,
      now: DateTime.now,
      every: defaultEvery,
    );
    WidgetsBinding.instance.addObserver(upkeep);
  }

  @visibleForTesting
  factory ArtworkCacheUpkeep.forTesting({
    required Future<bool> Function() trim,
    required DateTime Function() now,
    Duration every = defaultEvery,
  }) => ArtworkCacheUpkeep._(trim: trim, now: now, every: every);

  final Future<bool> Function() _trim;
  final DateTime Function() _now;
  final Duration every;
  DateTime _lastTrim;
  bool _running = false;

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.hidden || state == AppLifecycleState.paused) unawaited(trimIfDue());
  }

  @visibleForTesting
  Future<void> trimIfDue() async {
    if (_running || _now().difference(_lastTrim) < every) return;
    _running = true;
    try {
      if (await _trim()) {
        _lastTrim = _now();
        appLogger.d('Artwork cache trimmed');
      }
    } catch (e) {
      appLogger.d('Artwork cache trim failed', error: e);
    } finally {
      _running = false;
    }
  }
}
