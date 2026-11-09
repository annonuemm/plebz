import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:plezy/media/ids.dart';
import 'package:plezy/media/media_backend.dart';
import 'package:plezy/media/media_hub.dart';
import 'package:plezy/media/media_item.dart';
import 'package:plezy/media/media_kind.dart';
import 'package:plezy/i18n/strings.g.dart';
import 'package:plezy/media/media_library.dart';
import 'package:plezy/media/media_server_client.dart';
import 'package:plezy/media/server_capabilities.dart';
import 'package:plezy/media/library_change_event.dart';
import 'package:plezy/providers/discover_provider.dart';
import 'package:plezy/providers/hidden_libraries_provider.dart';
import 'package:plezy/providers/libraries_provider.dart';
import 'package:plezy/providers/multi_server_provider.dart';
import 'package:plezy/services/brand_rows_service.dart';
import 'package:plezy/services/hidden_continue_watching_store.dart';
import 'package:plezy/services/data_aggregation_service.dart';
import 'package:plezy/services/library_events/library_event_service.dart';
import 'package:plezy/services/multi_server_manager.dart';
import 'package:plezy/services/settings_service.dart';
import 'package:plezy/services/recommendation_feedback_store.dart';
import 'package:plezy/services/recommendations_service.dart';
import 'package:plezy/services/streaming_brands.dart';
import 'package:plezy/services/watch_progress/tracker_progress_controller.dart';
import 'package:plezy/utils/deletion_notifier.dart';
import 'package:plezy/utils/watch_state_notifier.dart';
import 'package:plezy/utils/library_content_notifier.dart';

import '../test_helpers/prefs.dart';
import '../test_helpers/media_items.dart';

MediaItem _resumed(MediaItem item, {required int positionMs}) => item.copyWith(viewOffsetMs: positionMs);

MediaItem _item(
  String id, {
  String? parentId,
  String? grandparentId,
  MediaKind kind = MediaKind.episode,
  String serverId = 'server_1',
}) => testMediaItem(
  id: id,
  backend: MediaBackend.plex,
  kind: kind,
  title: id,
  serverId: serverId,
  serverName: 'Server',
  parentId: parentId,
  grandparentId: grandparentId,
);

MediaHub _hub(
  String id, {
  String? identifier,
  String? libraryId,
  List<MediaItem>? items,
  String serverId = 'server_1',
}) => MediaHub(
  id: id,
  title: id,
  type: 'movie',
  identifier: identifier,
  items: items ?? [_item('$id-item', serverId: serverId)],
  size: 1,
  libraryId: libraryId,
  serverId: serverId,
);

/// Counting fake — the provider's fetch-cost policy is the contract under
/// test: a durable watch event must cost exactly one on-deck call and zero hub
/// refetches, progress zero calls, an order change zero calls, and a hidden-set
/// change one full pass.
class _FakeAggregationService extends DataAggregationService {
  _FakeAggregationService(super.serverManager);

  int onDeckCalls = 0;
  int hubCalls = 0;
  Set<String>? lastOnDeckServerIds;
  Set<String>? lastHubsServerIds;
  Set<String>? onDeckSucceededServerIds;
  Set<String>? hubSucceededServerIds;
  Set<String> onDeckCancelledServerIds = const {};
  Set<String> hubCancelledServerIds = const {};
  Set<String> onDeckFailedServerIds = const {};
  Set<String> hubFailedServerIds = const {};
  List<MediaItem> Function() onDeckResult = () => const [];
  Map<String, List<MediaItem>> onDeckCopies = const {};
  List<MediaHub> Function() hubsResult = () => const [];
  Future<void>? onDeckGate;
  Future<void>? hubGate;
  Completer<void>? onDeckStarted;
  Completer<void>? hubStarted;

  @override
  Future<OnDeckAggregationResult> getOnDeckFromAllServers({
    int? limit,
    Set<String>? hiddenLibraryKeys,
    Set<String>? serverIds,
  }) async {
    onDeckCalls++;
    lastOnDeckServerIds = serverIds;
    final started = onDeckStarted;
    if (started != null && !started.isCompleted) started.complete();
    final gate = onDeckGate;
    if (gate != null) await gate;
    final items = onDeckResult();
    return (
      items: limit != null && items.length > limit ? items.sublist(0, limit) : items,
      copies: onDeckCopies,
      observedItems: [for (final item in items) (item: item, clientScope: null)],
      succeededServerIds: onDeckSucceededServerIds ?? serverIds ?? const {'server_1'},
      cancelledServerIds: onDeckCancelledServerIds,
      failedServerIds: onDeckFailedServerIds,
    );
  }

  @override
  Future<HubAggregationResult> getHubsFromAllServers({
    int? limit,
    Set<String>? hiddenLibraryKeys,
    bool useGlobalHubs = true,
    bool includePlaybackHubs = true,
    Set<String>? serverIds,
  }) async {
    hubCalls++;
    lastHubsServerIds = serverIds;
    final started = hubStarted;
    if (started != null && !started.isCompleted) started.complete();
    final gate = hubGate;
    if (gate != null) await gate;
    final hubs = hubsResult();
    return (
      hubs: hubs,
      observedItems: [
        for (final hub in hubs)
          for (final item in hub.items) (item: item, clientScope: null),
      ],
      succeededServerIds: hubSucceededServerIds ?? serverIds ?? const {'server_1'},
      cancelledServerIds: hubCancelledServerIds,
      failedServerIds: hubFailedServerIds,
    );
  }
}

class _FakeClient implements MediaServerClient {
  final String serverIdValue;
  final String serverNameValue;
  final List<String> fetchedItemIds = [];
  MediaItem? itemResult;
  final _PushChannel channel = _PushChannel();

  @override
  final Object authenticationSessionId = Object();

  @override
  LibraryEventChannel createLibraryEventChannel() => channel;

  _FakeClient({this.serverIdValue = 'server_1', this.serverNameValue = 'Server'});

  @override
  ServerId get serverId => ServerId(serverIdValue);

  @override
  String? get serverName => serverNameValue;

  @override
  MediaBackend get backend => MediaBackend.plex;

  @override
  ServerCapabilities get capabilities => ServerCapabilities.plex;

  @override
  Future<MediaItem?> fetchItem(String id, {bool useCache = true}) async {
    fetchedItemIds.add(id);
    return itemResult;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

/// Answers with whatever the test set, and remembers what it was asked.
class _FakeRecommendations extends RecommendationsService {
  _FakeRecommendations(super.serverManager);

  List<MediaItem> result = const [];
  int calls = 0;
  Set<String> lastExcluded = const {};
  RecommendationsSource lastSource = RecommendationsSource.all;
  int lastRotation = -1;
  List<MediaLibrary> lastLibraries = const [];
  List<MediaItem> lastLiked = const [];
  Set<String> lastDisliked = const {};

  @override
  Future<List<MediaItem>> recommend({
    required List<MediaLibrary> libraries,
    Set<String> excludeKeys = const {},
    List<MediaItem> excludeItems = const [],
    List<MediaItem> underWay = const [],
    List<MediaItem> liked = const [],
    Set<String> disliked = const {},
    Set<String> heldBack = const {},
    RecommendationsSource source = RecommendationsSource.all,
    int limit = 20,
    int rotation = 0,
  }) async {
    calls++;
    lastLiked = liked;
    lastDisliked = disliked;
    lastLibraries = libraries;
    lastExcluded = excludeKeys;
    lastSource = source;
    lastRotation = rotation;
    return result;
  }
}

/// Brand rows on demand: [result] per brand, counted.
class _FakeBrandRows extends BrandRowsService {
  _FakeBrandRows(super.serverManager);

  Map<StreamingBrand, List<MediaItem>> result = const {};
  List<MediaItem> everything = const [];
  int calls = 0;
  List<StreamingBrand> lastBrands = const [];
  List<MediaLibrary> lastLibraries = const [];

  @override
  Future<List<BrandRow>> rows({
    required List<MediaLibrary> libraries,
    required List<StreamingBrand> brands,
    DateTime Function() now = DateTime.now,
  }) async {
    calls++;
    lastBrands = brands;
    lastLibraries = libraries;
    return [
      for (final brand in brands)
        if (result[brand] case final items? when items.isNotEmpty) (brand: brand, items: items, more: true),
    ];
  }

  @override
  Future<List<MediaItem>> all({
    required StreamingBrand brand,
    required List<MediaLibrary> libraries,
    DateTime Function() now = DateTime.now,
  }) async => everything;
}

class _PushChannel implements LibraryEventChannel {
  final _events = StreamController<LibraryChangeEvent>.broadcast();

  @override
  Stream<LibraryChangeEvent> get events => _events.stream;

  void emit(LibraryChangeEvent event) => _events.add(event);

  @override
  void start() {}

  @override
  void stop() {}

  @override
  void dispose() => unawaited(_events.close());
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  late _FakeClient client;
  late MultiServerManager manager;
  late _FakeAggregationService aggregation;
  late MultiServerProvider multiServer;
  late HiddenLibrariesProvider hiddenLibraries;
  late LibrariesProvider libraries;
  late DiscoverProvider provider;
  late _FakeRecommendations recommendations;
  late _FakeBrandRows brandRows;
  late List<(String, List<MediaItem>)> shelfSyncs;
  bool isBinding = false;
  bool playbackActive = false;
  late DateTime currentTime;

  Future<void> initializeFixture() async {
    resetSharedPreferencesForTest();
    HiddenContinueWatchingStore.debugReset();
    addTearDown(HiddenContinueWatchingStore.debugReset);
    SettingsService.resetForTesting();
    await SettingsService.getInstance();
    isBinding = false;
    playbackActive = false;
    currentTime = DateTime(2026, 1, 1, 12);
    shelfSyncs = [];

    client = _FakeClient();
    manager = MultiServerManager()..debugRegisterClientForTesting(client);
    aggregation = _FakeAggregationService(manager);
    multiServer = MultiServerProvider(manager, aggregation);
    hiddenLibraries = HiddenLibrariesProvider();
    await hiddenLibraries.ensureInitialized();
    libraries = LibrariesProvider();
    recommendations = _FakeRecommendations(manager);
    brandRows = _FakeBrandRows(manager);
    provider = DiscoverProvider(
      multiServer,
      hiddenLibraries,
      libraries,
      profileId: 'profile-a',
      isProfileBinding: () => isBinding,
      recommendations: recommendations,
      brandRows: brandRows,
      isRefreshBlocked: () => playbackActive,
      now: () => currentTime,
      syncSystemShelf: (owner, items) async => shelfSyncs.add((owner, List<MediaItem>.of(items))),
    );
  }

  void disposeFixture() {
    provider.dispose();
    libraries.dispose();
    hiddenLibraries.dispose();
    multiServer.dispose();
  }

  setUp(initializeFixture);
  tearDown(disposeFixture);

  group('recommendation row', () {
    /// Read the row again, as a change of its source does.
    Future<void> settingsReload() async {
      final settings = await SettingsService.getInstance();
      final current = settings.read(PlebzPrefs.recommendationsSource);
      await settings.write(
        PlebzPrefs.recommendationsSource,
        current == RecommendationsSource.all ? RecommendationsSource.plex : RecommendationsSource.all,
      );
      await pumpEventQueue();
    }

    test('sits ahead of the server rows, under continue watching', () async {
      // The server rows are re-sorted into library order on every pass; this
      // one belongs directly under Continue Watching wherever they land.
      aggregation.onDeckResult = () => [_item('watching')];
      aggregation.hubsResult = () => [MediaHub(id: 'h1', title: 'Movies', type: 'movie', items: [], size: 0)];
      recommendations.result = [_item('suggested')];

      await provider.load();
      await pumpEventQueue();

      expect(provider.hubs.first.title, t.discover.recommendedForYou);
      expect(provider.hubs.map((hub) => hub.title), containsAllInOrder([t.discover.recommendedForYou, 'Movies']));
    });

    test('what is already in continue watching is not offered again', () async {
      aggregation.onDeckResult = () => [_item('watching')];
      recommendations.result = [_item('suggested')];

      await provider.load();
      await pumpEventQueue();

      expect(recommendations.lastExcluded, contains('server_1:watching'));
    });

    test('the chosen source scope reaches the service', () async {
      final settings = await SettingsService.getInstance();
      await settings.write(PlebzPrefs.recommendationsSource, RecommendationsSource.jellyfin);
      recommendations.result = [_item('suggested')];

      await provider.load();
      await pumpEventQueue();

      expect(recommendations.lastSource, RecommendationsSource.jellyfin);
    });

    test('an empty answer leaves no empty row behind', () async {
      recommendations.result = const [];

      await provider.load();
      await pumpEventQueue();

      expect(provider.hubs.where((hub) => hub.title == t.discover.recommendedForYou), isEmpty);
    });

    test('the switch keeps it off the page and off the network', () async {
      final settings = await SettingsService.getInstance();
      await settings.write(PlebzPrefs.showRecommendationsRow, false);
      recommendations.result = [_item('suggested')];

      await provider.load();
      await pumpEventQueue();

      expect(recommendations.calls, 0, reason: 'switched off costs no requests');
      expect(provider.hubs.where((hub) => hub.title == t.discover.recommendedForYou), isEmpty);
    });

    test('"Weniger davon" takes the title off the row at once and keeps it out of the next reading', () async {
      RecommendationFeedbackStore.debugReset();
      addTearDown(RecommendationFeedbackStore.debugReset);
      recommendations.result = [_item('suggested'), _item('other')];
      await provider.load();
      await pumpEventQueue();
      expect(provider.hubs.first.items.map((item) => item.id), ['suggested', 'other']);

      await provider.lessLikeThis(_item('suggested'));
      await pumpEventQueue();
      expect(provider.hubs.first.items.map((item) => item.id), ['other'], reason: 'gone at once');

      await settingsReload();
      expect(recommendations.lastDisliked, contains(RecommendationsService.copyKeyOf(_item('suggested'))));
    });

    test('"Mehr davon" makes the title a seed of the next reading, and a reset forgets both', () async {
      RecommendationFeedbackStore.debugReset();
      addTearDown(RecommendationFeedbackStore.debugReset);
      recommendations.result = [_item('suggested')];
      await provider.load();
      await pumpEventQueue();

      await provider.moreLikeThis(_item('suggested'));
      await settingsReload();
      expect(recommendations.lastLiked.map((item) => item.id), ['suggested']);

      await provider.resetRecommendationFeedback();
      await pumpEventQueue();
      expect(recommendations.lastLiked, isEmpty);
      expect(recommendations.lastDisliked, isEmpty);
    });

    test('libraries that arrive after the home rows read the row again', () async {
      // At a cold start the rows can land before the library list does; the
      // row was then read out of no libraries and stayed away.
      recommendations.result = [_item('suggested')];
      await provider.load();
      await pumpEventQueue();
      expect(recommendations.lastLibraries, isEmpty);
      final callsBefore = recommendations.calls;

      MediaLibrary lib(String id) => MediaLibrary(id: id, backend: MediaBackend.plex, title: id, serverId: 'server_1');
      await libraries.updateLibraryOrder([lib('lib-1'), lib('lib-2')]);
      await pumpEventQueue();

      expect(recommendations.calls, callsBefore + 1);
      expect(recommendations.lastLibraries.map((library) => library.id), ['lib-1', 'lib-2']);
      expect(provider.hubs.first.title, t.discover.recommendedForYou);
    });

    test('switching it on shows the row at once, and off takes it away', () async {
      // It used to be read only after a page load, so a row switched on in
      // the settings stayed away until the next one.
      final settings = await SettingsService.getInstance();
      await settings.write(PlebzPrefs.showRecommendationsRow, false);
      recommendations.result = [_item('suggested')];
      await provider.load();
      await pumpEventQueue();
      expect(provider.hubs.where((hub) => hub.title == t.discover.recommendedForYou), isEmpty);

      await settings.write(PlebzPrefs.showRecommendationsRow, true);
      await pumpEventQueue();
      expect(provider.hubs.first.title, t.discover.recommendedForYou);

      await settings.write(PlebzPrefs.showRecommendationsRow, false);
      await pumpEventQueue();
      expect(provider.hubs.where((hub) => hub.title == t.discover.recommendedForYou), isEmpty);
    });
  });

  group('brand rows', () {
    List<String> titles() => [for (final hub in provider.hubs) hub.title];

    Future<void> switchOn() async {
      final settings = await SettingsService.getInstance();
      await settings.write(PlebzPrefs.showBrandRows, true);
      await pumpEventQueue();
    }

    test('off by default: no row and no request', () async {
      brandRows.result = {
        StreamingBrand.netflix: [_item('n1', kind: MediaKind.show)],
      };
      await provider.load();
      await pumpEventQueue();

      expect(brandRows.calls, 0);
      expect(provider.hubs.where(isBrandRowHub), isEmpty);
    });

    test('switched on, one row per service with titles, under the recommendations', () async {
      aggregation.hubsResult = () => [MediaHub(id: 'h1', title: 'Movies', type: 'movie', items: [], size: 0)];
      recommendations.result = [_item('suggested')];
      brandRows.result = {
        StreamingBrand.netflix: [_item('n1', kind: MediaKind.show)],
        StreamingBrand.prime: [_item('p1', kind: MediaKind.movie)],
      };
      await switchOn();
      await provider.load();
      await pumpEventQueue();

      expect(titles(), [t.discover.recommendedForYou, 'Netflix', 'Prime Video', 'Movies']);
      expect(brandRows.lastBrands, BrandRowsLayout.standard.visible, reason: 'the standard services, in order');
    });

    test('the chosen place moves the block without asking the servers again', () async {
      aggregation.hubsResult = () => [MediaHub(id: 'h1', title: 'Movies', type: 'movie', items: [], size: 0)];
      recommendations.result = [_item('suggested')];
      brandRows.result = {
        StreamingBrand.netflix: [_item('n1', kind: MediaKind.show)],
      };
      await switchOn();
      await provider.load();
      await pumpEventQueue();
      final callsBefore = brandRows.calls;
      final settings = await SettingsService.getInstance();

      await settings.write(PlebzPrefs.brandRowsPosition, BrandRowsPosition.top);
      await pumpEventQueue();
      expect(titles(), ['Netflix', t.discover.recommendedForYou, 'Movies']);

      await settings.write(PlebzPrefs.brandRowsPosition, BrandRowsPosition.bottom);
      await pumpEventQueue();
      expect(titles(), [t.discover.recommendedForYou, 'Movies', 'Netflix']);
      expect(brandRows.calls, callsBefore);
    });

    test('a service with nothing is no row', () async {
      brandRows.result = {
        StreamingBrand.netflix: [_item('n1', kind: MediaKind.show)],
      };
      await switchOn();
      await provider.load();
      await pumpEventQueue();

      expect(provider.hubs.where(isBrandRowHub).map((hub) => hub.title), ['Netflix']);
    });

    test('another pass in the same period keeps the rows as they are', () async {
      // The servers answer in random order: reading again would reshuffle a
      // row the viewer may be walking along.
      brandRows.result = {
        StreamingBrand.netflix: [_item('n1', kind: MediaKind.show)],
      };
      await switchOn();
      await provider.load();
      await pumpEventQueue();
      final callsBefore = brandRows.calls;

      await provider.refreshNow();
      await pumpEventQueue();
      expect(brandRows.calls, callsBefore);

      currentTime = currentTime.add(RecommendationsService.rotationPeriod);
      provider.refreshRecommendationsIfStale();
      await pumpEventQueue();
      expect(brandRows.calls, callsBefore + 1, reason: 'a new period reads them again');
    });

    test('a changed arrangement reads them again, and off takes them away', () async {
      brandRows.result = {
        StreamingBrand.netflix: [_item('n1', kind: MediaKind.show)],
        StreamingBrand.sky: [_item('s1', kind: MediaKind.show)],
      };
      await switchOn();
      await provider.load();
      await pumpEventQueue();
      expect(provider.hubs.where(isBrandRowHub).map((hub) => hub.title), ['Netflix'], reason: 'Sky is off by default');

      final settings = await SettingsService.getInstance();
      final withSky = BrandRowsLayout.standard.withHidden(StreamingBrand.sky, false);
      await settings.write(PlebzPrefs.brandRowsLayout, withSky.encode());
      await pumpEventQueue();
      expect(provider.hubs.where(isBrandRowHub).map((hub) => hub.title), ['Netflix', 'Sky']);

      await settings.write(PlebzPrefs.showBrandRows, false);
      await pumpEventQueue();
      expect(provider.hubs.where(isBrandRowHub), isEmpty);
    });

    test('hidden libraries are left out', () async {
      MediaLibrary lib(String id) => MediaLibrary(id: id, backend: MediaBackend.plex, title: id, serverId: 'server_1');
      await libraries.updateLibraryOrder([lib('lib-1'), lib('lib-2')]);
      await hiddenLibraries.hideLibrary(lib('lib-2').globalKey);
      await switchOn();
      await provider.load();
      await pumpEventQueue();

      expect(brandRows.lastLibraries.map((library) => library.id), ['lib-1']);
    });

    test('"Alle" reads every title of the brand; other rows get no loader', () async {
      brandRows.result = {
        StreamingBrand.netflix: [_item('n1', kind: MediaKind.show)],
      };
      brandRows.everything = [_item('n1', kind: MediaKind.show), _item('n2', kind: MediaKind.show)];
      await switchOn();
      await provider.load();
      await pumpEventQueue();

      final row = provider.hubs.firstWhere(isBrandRowHub);
      expect(row.more, isTrue);
      final loader = provider.brandRowLoader(row);
      expect(loader, isNotNull);
      expect((await loader!()).map((item) => item.id), ['n1', 'n2']);
      expect(provider.brandRowLoader(_hub('h1')), isNull);
    });
  });

  test('load publishes on-deck and hubs; concurrent calls coalesce', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];

    // Three synchronous calls: one in-flight pass plus at most one trailing
    // pass (a request arriving mid-load must observe its own fresh fetch).
    await Future.wait([provider.load(), provider.load(), provider.load()]);

    expect(provider.onDeck.map((i) => i.id), ['a']);
    expect(provider.hubs.map((h) => h.id), ['hub-1']);
    expect(provider.isLoading, isFalse);
    expect(provider.areHubsLoading, isFalse);
    expect(provider.errorMessage, isNull);
    expect(aggregation.onDeckCalls, 2);
    expect(aggregation.hubCalls, 2);
  });

  test('a failed in-flight pass still runs one coalesced trailing pass', () async {
    final gate = Completer<void>();
    aggregation.onDeckGate = gate.future;
    aggregation.onDeckStarted = Completer<void>();
    aggregation.onDeckResult = () {
      if (aggregation.onDeckCalls == 1) throw Exception('first pass failed');
      return [_item('recovered')];
    };
    aggregation.hubsResult = () => [_hub('hub-1')];

    final first = provider.load();
    await aggregation.onDeckStarted!.future;
    final coalesced = provider.load();
    gate.complete();
    await Future.wait([first, coalesced]);

    expect(aggregation.onDeckCalls, 2);
    expect(aggregation.hubCalls, 2);
    expect(provider.onDeck.map((item) => item.id), ['recovered']);
    expect(provider.errorMessage, isNull);
  });

  test('dispose during an in-flight coalesced load prevents trailing work and commits', () async {
    final scoped = DiscoverProvider(
      multiServer,
      hiddenLibraries,
      libraries,
      profileId: 'profile-a',
      isProfileBinding: () => isBinding,
    );
    final gate = Completer<void>();
    aggregation.onDeckGate = gate.future;
    aggregation.hubGate = gate.future;
    aggregation.onDeckStarted = Completer<void>();
    aggregation.hubStarted = Completer<void>();
    aggregation.onDeckResult = () => [_item('late')];
    aggregation.hubsResult = () => [_hub('late-hub')];

    final first = scoped.load();
    await Future.wait([aggregation.onDeckStarted!.future, aggregation.hubStarted!.future]);
    final coalesced = scoped.load();
    scoped.dispose();
    gate.complete();
    await Future.wait([first, coalesced]);

    expect(aggregation.onDeckCalls, 1);
    expect(aggregation.hubCalls, 1);
    expect(scoped.onDeck, isEmpty);
    expect(scoped.hubs, isEmpty);
    expect(scoped.loadGeneration, 0);

    await scoped.load();
    await scoped.syncToOnlineServers({'server_1'});
    expect(aggregation.onDeckCalls, 1);
    expect(aggregation.hubCalls, 1);
  });

  test('limits the preview row and probes for more', () async {
    aggregation.onDeckResult = () => [for (var i = 0; i < 30; i++) _item('item-$i')];

    await provider.load();

    expect(provider.onDeck, hasLength(DiscoverProvider.continueWatchingPreviewLimit));
    expect(provider.hasMoreContinueWatching, isTrue);
  });

  test('locally hidden entries are dropped before the preview row is cut', () async {
    // Hiding the first title must promote the next one into the row rather
    // than leaving the row one short.
    final store = HiddenContinueWatchingStore.forProfile('profile-a');
    await store.hide(_item('item-0'));
    aggregation.onDeckResult = () => [for (var i = 0; i < 30; i++) _item('item-$i')];

    await provider.load();

    expect(provider.onDeck.map((item) => item.id), isNot(contains('item-0')));
    expect(provider.onDeck, hasLength(DiscoverProvider.continueWatchingPreviewLimit));
  });

  test('a hidden entry returns once it has been watched further', () async {
    final store = HiddenContinueWatchingStore.forProfile('profile-a');
    await store.hide(_item('item-0'));
    aggregation.onDeckResult = () => [_resumed(_item('item-0'), positionMs: 900000)];

    await provider.load();

    expect(provider.onDeck.map((item) => item.id), contains('item-0'));
  });

  test('filters playback-progress hubs that duplicate the continue watching row', () async {
    aggregation.hubsResult = () => [
      _hub('keep'),
      _hub('cw', identifier: 'home.continue'),
      _hub('od', identifier: 'home.ondeck'),
      _hub('nu', identifier: 'home.nextup'),
    ];

    await provider.load();

    expect(provider.hubs.map((h) => h.id), ['keep']);
  });

  test('watched and unwatched events refresh continue watching only', () async {
    aggregation.onDeckResult = () => [_item('ep-1', parentId: 'season-1')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    WatchStateNotifier().notifyWatched(item: _item('ep-1', parentId: 'season-1'));
    await pumpEventQueue();

    expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);
    expect(aggregation.hubCalls, hubCallsBefore);

    WatchStateNotifier().notifyWatched(item: _item('ep-1', parentId: 'season-1'), isNowWatched: false);
    await pumpEventQueue();

    expect(aggregation.onDeckCalls, onDeckCallsBefore + 2);
    expect(aggregation.hubCalls, hubCallsBefore);
  });

  test('news from a tracker-led profile\'s tracker refreshes continue watching only', () async {
    aggregation.onDeckResult = () => [_item('ep-1')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    final hubCallsBefore = aggregation.hubCalls;

    aggregation.onDeckResult = () => [_item('ep-2')];
    TrackerProgressController.instance.revision.value++;
    await pumpEventQueue();

    expect(provider.onDeck.map((item) => item.id), ['ep-2']);
    expect(aggregation.hubCalls, hubCallsBefore);
  });

  test('a tracker bound while the first pass runs — a profile switch — loads the page once more', () async {
    final gate = Completer<void>();
    aggregation.onDeckGate = gate.future;
    aggregation.onDeckStarted = Completer<void>();
    aggregation.onDeckResult = () => [_item(aggregation.onDeckCalls == 1 ? 'old-profile' : 'new-profile')];
    aggregation.hubsResult = () => [_hub('hub-1')];

    final first = provider.load();
    await aggregation.onDeckStarted!.future;
    TrackerProgressController.instance.revision.value++;
    gate.complete();
    await first;
    await pumpEventQueue();

    expect(aggregation.onDeckCalls, 2);
    expect(provider.onDeck.map((item) => item.id), ['new-profile']);
  });

  test('full, background, and delta publication forward the profile owner', () async {
    aggregation.onDeckResult = () => [_item('full')];
    aggregation.hubsResult = () => [_hub('hub')];
    await provider.load();
    await pumpEventQueue();
    expect(shelfSyncs, isNotEmpty);
    expect(shelfSyncs.every((sync) => sync.$1 == 'profile-a'), isTrue);

    shelfSyncs.clear();
    aggregation.onDeckResult = () => [_item('refresh')];
    await provider.refreshContinueWatching();
    await pumpEventQueue();
    expect(shelfSyncs.map((sync) => sync.$1), ['profile-a']);

    shelfSyncs.clear();
    aggregation.onDeckSucceededServerIds = {'server_2'};
    aggregation.hubSucceededServerIds = {'server_2'};
    aggregation.onDeckResult = () => [_item('delta', serverId: 'server_2')];
    aggregation.hubsResult = () => [_hub('delta-hub', serverId: 'server_2')];
    await provider.syncToOnlineServers({'server_1', 'server_2'});
    await pumpEventQueue();
    expect(shelfSyncs.map((sync) => sync.$1), ['profile-a']);
  });

  test('null profile owner never publishes to the system shelf', () async {
    final calls = <String>[];
    final ownerless = DiscoverProvider(
      multiServer,
      hiddenLibraries,
      libraries,
      profileId: null,
      isProfileBinding: () => isBinding,
      syncSystemShelf: (owner, items) async => calls.add(owner),
    );
    addTearDown(ownerless.dispose);
    aggregation.onDeckResult = () => [_item('private')];
    aggregation.hubsResult = () => [_hub('hub')];

    await ownerless.load();
    await pumpEventQueue();

    expect(calls, isEmpty);
  });

  test('each shelf drain pass publishes online server sources before shelf items', () async {
    final events = <String>[];
    final sourceClients = <List<MediaServerClient>>[];
    final scoped = DiscoverProvider(
      multiServer,
      hiddenLibraries,
      libraries,
      profileId: 'profile-a',
      isProfileBinding: () => isBinding,
      syncSystemShelf: (owner, items) async => events.add('sync:$owner'),
      syncServerSources: (owner, clients) async {
        events.add('sources:$owner');
        sourceClients.add(clients);
      },
    );
    addTearDown(scoped.dispose);
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];

    await scoped.load();
    await pumpEventQueue();

    expect(events, isNotEmpty);
    expect(events.length.isEven, isTrue);
    for (var i = 0; i < events.length; i += 2) {
      expect(events[i], 'sources:profile-a');
      expect(events[i + 1], 'sync:profile-a');
    }
    expect(sourceClients.first.single, same(client));
  });

  test('sub-threshold progress patches the row without refetching', () async {
    final playing = _item('ep-1').copyWith(durationMs: 100000, viewOffsetMs: 10000, viewCount: 0);
    aggregation.onDeckResult = () => [playing, for (var i = 2; i <= 21; i++) _item('ep-$i')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    await pumpEventQueue();
    shelfSyncs.clear();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    WatchStateNotifier().notifyProgress(item: playing, viewOffset: 30000, duration: 100000);
    await pumpEventQueue();

    expect(provider.onDeck.first.viewOffsetMs, 30000);
    expect(provider.onDeck.first.isWatched, isFalse);
    expect(provider.onDeck, hasLength(DiscoverProvider.continueWatchingPreviewLimit));
    expect(provider.hasMoreContinueWatching, isTrue);
    expect(aggregation.onDeckCalls, onDeckCallsBefore);
    expect(aggregation.hubCalls, hubCallsBefore);
    expect(shelfSyncs, hasLength(1));
    expect(shelfSyncs.single.$1, 'profile-a');
    expect(shelfSyncs.single.$2.first.viewOffsetMs, 30000);
  });

  group('copies behind a merged Continue Watching row', () {
    final hd = _item('movie-hd', kind: MediaKind.movie).copyWith(durationMs: 100000, viewOffsetMs: 10000);
    final uhd = _item('movie-uhd', kind: MediaKind.movie).copyWith(durationMs: 100000, viewOffsetMs: 20000);

    setUp(() {
      aggregation.onDeckResult = () => [hd, _item('other')];
      aggregation.onDeckCopies = {
        hd.globalKey: [uhd, hd],
      };
    });

    test('progress on an absorbed copy swaps it into the row without refetching', () async {
      await provider.load();
      await pumpEventQueue();
      final onDeckCallsBefore = aggregation.onDeckCalls;

      WatchStateNotifier().notifyProgress(item: uhd, viewOffset: 40000, duration: 100000);
      await pumpEventQueue();

      // The row shows the copy last played on this device, as the next
      // fetch's dedup would; the copy it replaced stays one pick away.
      expect(provider.onDeck.map((item) => item.id), ['movie-uhd', 'other']);
      expect(provider.onDeck.first.viewOffsetMs, 40000);
      expect(provider.continueWatchingCopiesOf(provider.onDeck.first).map((copy) => (copy.id, copy.viewOffsetMs)), [
        ('movie-uhd', 40000),
        ('movie-hd', 10000),
      ]);
      expect(aggregation.onDeckCalls, onDeckCallsBefore);
    });

    test('deleting an absorbed copy takes it out of the row\'s choices at once', () async {
      await provider.load();
      expect(provider.continueWatchingCopiesOf(hd).map((copy) => copy.id), ['movie-uhd', 'movie-hd']);
      // Hold the follow-up refetch so only the immediate reaction is observed.
      final refetch = Completer<void>();
      aggregation.onDeckGate = refetch.future;

      DeletionNotifier().notifyDeletedItem(item: uhd);
      await pumpEventQueue();

      expect(provider.onDeck.map((item) => item.id), ['movie-hd', 'other']);
      expect(provider.continueWatchingCopiesOf(hd), isEmpty);
      refetch.complete();
    });
  });

  test('watched-threshold progress refreshes continue watching only', () async {
    final playing = _item('ep-1').copyWith(durationMs: 100000, viewOffsetMs: 80000);
    aggregation.onDeckResult = () => [playing];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    WatchStateNotifier().notifyProgress(item: playing, viewOffset: 95000, duration: 100000);
    await pumpEventQueue();

    expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);
    expect(aggregation.hubCalls, hubCallsBefore);
  });

  test('removal event drops the row immediately, then refreshes in background', () async {
    aggregation.onDeckResult = () => [_item('ep-1'), _item('ep-2')];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    var sawImmediateRemoval = false;
    provider.addListener(() {
      if (provider.onDeck.length == 1 && provider.onDeck.single.id == 'ep-2') {
        sawImmediateRemoval = true;
      }
    });
    aggregation.onDeckResult = () => [_item('ep-2')];

    WatchStateNotifier().notifyRemovedFromContinueWatching(item: _item('ep-1'));
    await pumpEventQueue();

    expect(sawImmediateRemoval, isTrue);
    expect(provider.onDeck.map((i) => i.id), ['ep-2']);
    expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);
    expect(aggregation.hubCalls, hubCallsBefore);
  });

  test('watched event drops the row immediately, before the refetch answers', () async {
    aggregation.onDeckResult = () => [_item('ep-1'), _item('ep-2')];
    await provider.load();

    // A finished item has no business on the shelf, so the row must go now
    // rather than a round trip later — and it must not come back if the
    // backend is still returning it (#1812).
    var sawImmediateRemoval = false;
    provider.addListener(() {
      if (provider.onDeck.length == 1 && provider.onDeck.single.id == 'ep-2') {
        sawImmediateRemoval = true;
      }
    });
    aggregation.onDeckResult = () => [_item('ep-2')];

    WatchStateNotifier().notifyWatched(item: _item('ep-1'));
    await pumpEventQueue();

    expect(sawImmediateRemoval, isTrue);
    expect(provider.onDeck.map((i) => i.id), ['ep-2']);
  });

  test('marking a show watched drops its on-deck episode', () async {
    aggregation.onDeckResult = () => [_item('ep-1', parentId: 'season-1', grandparentId: 'show-1'), _item('ep-2')];
    await provider.load();
    aggregation.onDeckResult = () => [_item('ep-2')];

    WatchStateNotifier().notifyWatched(item: _item('show-1', kind: MediaKind.show));
    await pumpEventQueue();

    expect(provider.onDeck.map((i) => i.id), ['ep-2']);
  });

  test('threshold-crossing progress drops the row too', () async {
    aggregation.onDeckResult = () => [_item('ep-1'), _item('ep-2')];
    await provider.load();
    aggregation.onDeckResult = () => [_item('ep-2')];

    WatchStateNotifier().notifyProgress(item: _item('ep-1'), viewOffset: 95000, duration: 100000);
    await pumpEventQueue();

    expect(provider.onDeck.map((i) => i.id), ['ep-2']);
  });

  test('unwatched event evicts nothing', () async {
    aggregation.onDeckResult = () => [_item('ep-1'), _item('ep-2')];
    await provider.load();

    var sawShorterList = false;
    provider.addListener(() {
      if (provider.onDeck.length < 2) sawShorterList = true;
    });

    WatchStateNotifier().notifyWatched(item: _item('ep-1'), isNowWatched: false);
    await pumpEventQueue();

    expect(sawShorterList, isFalse);
    expect(provider.onDeck.map((i) => i.id), ['ep-1', 'ep-2']);
  });

  test('deletion drops the item from on-deck and hubs, then refreshes continue watching only', () async {
    aggregation.onDeckResult = () => [_item('ep-1'), _item('ep-2')];
    aggregation.hubsResult = () => [
      _hub('hub-1', items: [_item('ep-1'), _item('other')]),
    ];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    var sawImmediateRemoval = false;
    provider.addListener(() {
      if (provider.onDeck.length == 1 && provider.onDeck.single.id == 'ep-2') {
        sawImmediateRemoval = true;
      }
    });
    aggregation.onDeckResult = () => [_item('ep-2')];

    DeletionNotifier().notifyDeletedItem(item: _item('ep-1'));
    await pumpEventQueue();

    expect(sawImmediateRemoval, isTrue);
    expect(provider.onDeck.map((i) => i.id), ['ep-2']);
    expect(provider.hubs.single.items.map((i) => i.id), ['other']);
    expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);
    expect(aggregation.hubCalls, hubCallsBefore);
  });

  testWidgets('service push eviction obeys playback and cooldown reconciliation', (tester) async {
    // Futures and stream listeners must belong to the widget test's fake clock.
    disposeFixture();
    await initializeFixture();
    aggregation.onDeckResult = () => [
      _item('episode', grandparentId: 'show'),
      _item('episode', grandparentId: 'show', serverId: 'server_2'),
      _item('survivor'),
    ];
    aggregation.hubsResult = () => [
      _hub(
        'hub',
        items: [
          _item('episode', grandparentId: 'show'),
          _item('survivor'),
        ],
      ),
    ];
    await provider.load();
    final service = LibraryEventService(manager)..sync();
    addTearDown(service.dispose);
    client.channel.emit(
      LibraryChangeEvent(serverId: ServerId('server_1'), itemsRemoved: true, removedItemIds: const {'show'}),
    );
    await tester.pump();
    expect(provider.onDeck.map((item) => item.globalKey), ['server_2:episode', 'server_1:survivor']);
    expect(provider.hubs.single.items.map((item) => item.id), ['survivor']);
    expect(aggregation.onDeckCalls, 1, reason: 'the deletion fan-out must not bypass the coarse cooldown');
    expect(aggregation.hubCalls, 1);
    await tester.pump(const Duration(seconds: 4));
    expect(aggregation.onDeckCalls, 1);

    playbackActive = true;
    await tester.pump(const Duration(minutes: 3));
    expect(aggregation.onDeckCalls, 1, reason: 'expiry does not authorize network work during playback');
    expect(aggregation.hubCalls, 1);
    aggregation.onDeckResult = () => [_item('replacement')];
    aggregation.hubsResult = () => [_hub('reconciled')];
    playbackActive = false;
    await tester.pump(const Duration(seconds: 16));
    await tester.pump();
    expect(aggregation.onDeckCalls, 2);
    expect(aggregation.hubCalls, 2);
    expect(provider.onDeck.single.id, 'replacement');
    expect(provider.hubs.single.id, 'reconciled');
    await tester.pump(const Duration(minutes: 3));
    expect(aggregation.onDeckCalls, 2, reason: 'one coalesced reconciliation, not a second deletion follow-up');
  });

  for (final removalCount in [25, 26]) {
    testWidgets('service batch of $removalCount removals has one paced reconciliation', (tester) async {
      disposeFixture();
      await initializeFixture();
      aggregation.onDeckResult = () => [_item('removed'), _item('survivor')];
      await provider.load();
      final service = LibraryEventService(manager)..sync();
      addTearDown(service.dispose);
      client.channel.emit(
        LibraryChangeEvent(
          serverId: ServerId('server_1'),
          itemsRemoved: true,
          removedItemIds: {'removed', for (var i = 1; i < removalCount; i++) 'unloaded-$i'},
        ),
      );
      await tester.pump();
      expect(provider.onDeck.map((item) => item.id), removalCount == 25 ? ['survivor'] : ['removed', 'survivor']);
      expect(aggregation.onDeckCalls, 1);
      aggregation.onDeckResult = () => [_item('survivor')];
      await tester.pump(const Duration(seconds: 4));
      await tester.pump(const Duration(minutes: 2, seconds: 1));
      await tester.pump();
      expect(provider.onDeck.single.id, 'survivor');
      expect(aggregation.onDeckCalls, 2);
      expect(aggregation.hubCalls, 2);
    });
  }

  test('deleting an ancestor removes its episodes from continue watching', () async {
    aggregation.onDeckResult = () => [_item('ep-1', grandparentId: 'show-1'), _item('ep-2')];
    await provider.load();
    aggregation.onDeckResult = () => [_item('ep-2')];

    DeletionNotifier().notifyDeletedItem(item: _item('show-1', kind: MediaKind.show));
    await pumpEventQueue();

    expect(provider.onDeck.map((i) => i.id), ['ep-2']);
  });

  test('download-only deletion leaves lists untouched and triggers no refetch', () async {
    aggregation.onDeckResult = () => [_item('ep-1')];
    aggregation.hubsResult = () => [
      _hub('hub-1', items: [_item('ep-1')]),
    ];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    DeletionNotifier().notifyDeletedItem(item: _item('ep-1'), isDownloadOnly: true);
    await pumpEventQueue();

    expect(provider.onDeck.map((i) => i.id), ['ep-1']);
    expect(provider.hubs.single.items.map((i) => i.id), ['ep-1']);
    expect(aggregation.onDeckCalls, onDeckCallsBefore);
    expect(aggregation.hubCalls, hubCallsBefore);
  });

  test('a deletion evicts only the emitting server\'s copy of a colliding id', () async {
    // Plex rating keys are small sequential integers, so two servers
    // routinely hold the same raw id; push removals made deletion an
    // automated event (#1646) and must not evict the other server's item.
    aggregation.onDeckResult = () => [_item('42', serverId: 'server_1'), _item('42', serverId: 'server_2')];
    aggregation.hubsResult = () => [
      _hub(
        'hub-1',
        items: [
          _item('42', serverId: 'server_1'),
          _item('42', serverId: 'server_2'),
        ],
      ),
    ];
    await provider.load();

    // The deletion's follow-up Continue Watching refresh refetches from the
    // server, whose truth no longer contains server_2's copy.
    aggregation.onDeckResult = () => [_item('42', serverId: 'server_1')];
    DeletionNotifier().notifyDeletedItem(item: _item('42', serverId: 'server_2'));
    await pumpEventQueue();

    expect(provider.onDeck.map((i) => i.serverId), ['server_1']);
    expect(provider.hubs.single.items.map((i) => i.serverId), ['server_1']);
  });

  test('a watched event evicts only the emitting server\'s copy of a colliding id', () async {
    aggregation.onDeckResult = () => [_item('42', serverId: 'server_1'), _item('42', serverId: 'server_2')];
    await provider.load();

    // Hold the trailing refresh open so the immediate eviction is observable.
    final gate = Completer<void>();
    aggregation.onDeckGate = gate.future;
    aggregation.onDeckStarted = Completer<void>();

    WatchStateNotifier().notifyWatched(item: _item('42', serverId: 'server_1'));
    await aggregation.onDeckStarted!.future;

    expect(provider.onDeck.map((item) => item.globalKey), ['server_2:42']);

    gate.complete();
    await pumpEventQueue();
  });

  test('library order change re-sorts hubs without any refetch', () async {
    aggregation.hubsResult = () => [_hub('hub-lib2', libraryId: 'lib-2'), _hub('hub-lib1', libraryId: 'lib-1')];
    await provider.load();
    expect(provider.hubs.map((h) => h.id), ['hub-lib2', 'hub-lib1']);
    final hubCallsBefore = aggregation.hubCalls;

    MediaLibrary lib(String id) => MediaLibrary(id: id, backend: MediaBackend.plex, title: id, serverId: 'server_1');
    await libraries.updateLibraryOrder([lib('lib-1'), lib('lib-2')]);
    await pumpEventQueue();

    expect(provider.hubs.map((h) => h.id), ['hub-lib1', 'hub-lib2']);
    expect(aggregation.hubCalls, hubCallsBefore);
  });

  test('hidden-library change triggers exactly one full reload', () async {
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    await hiddenLibraries.hideLibrary('server_1:lib-1');
    await pumpEventQueue();

    expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);
    expect(aggregation.hubCalls, hubCallsBefore + 1);
  });

  test('refreshContinueWatching never flips states or surfaces errors', () async {
    aggregation.onDeckResult = () => [_item('a')];
    await provider.load();

    aggregation.onDeckResult = () => throw Exception('server down');
    await provider.refreshContinueWatching();

    expect(provider.onDeck.map((i) => i.id), ['a']);
    expect(provider.errorMessage, isNull);
    expect(provider.isLoading, isFalse);
  });

  test('load failure surfaces the error and ends both loading states', () async {
    aggregation.onDeckResult = () => throw Exception('boom');

    await provider.load();

    expect(provider.errorMessage, contains('boom'));
    expect(provider.isLoading, isFalse);
    expect(provider.areHubsLoading, isFalse);
  });

  test('no servers while the profile binder runs stays loading instead of erroring', () async {
    final emptyManager = MultiServerManager();
    final emptyAggregation = _FakeAggregationService(emptyManager);
    final emptyMultiServer = MultiServerProvider(emptyManager, emptyAggregation);
    addTearDown(emptyMultiServer.dispose);
    final binderProvider = DiscoverProvider(
      emptyMultiServer,
      hiddenLibraries,
      libraries,
      profileId: 'profile-a',
      isProfileBinding: () => isBinding,
    );
    addTearDown(binderProvider.dispose);

    isBinding = true;
    await binderProvider.load();
    expect(binderProvider.isLoading, isTrue);
    expect(binderProvider.errorMessage, isNull);

    isBinding = false;
    await binderProvider.load();
    expect(binderProvider.isLoading, isFalse);
    expect(binderProvider.errorMessage, isNotNull);
  });

  test('nothing is fetched while the profile binder runs (#2599)', () async {
    // A profile switch mounts the new session while the shared Plex client
    // still carries the previous user's token: a fetch here returns that
    // user's rows, and a pass still in flight at settle swallows the prime.
    isBinding = true;
    await provider.load();
    await provider.refreshContinueWatching();

    expect(aggregation.onDeckCalls, 0);
    expect(aggregation.hubCalls, 0);
    expect(provider.isLoading, isTrue);
    expect(provider.areHubsLoading, isTrue);
    expect(provider.isLoadInFlight, isFalse, reason: 'the settle prime must not ride along with a skipped pass');
    expect(shelfSyncs, isEmpty);

    isBinding = false;
    aggregation.onDeckResult = () => [_item('rebound')];
    aggregation.hubsResult = () => [_hub('rebound-hub')];
    await provider.load();

    expect(provider.onDeck.map((i) => i.id), ['rebound']);
    expect(provider.hubs.map((h) => h.id), ['rebound-hub']);
  });

  test('a rebind of the active profile keeps loaded content on screen', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();

    isBinding = true;
    await provider.load();
    await provider.refreshContinueWatching();

    expect(aggregation.onDeckCalls, 1);
    expect(aggregation.hubCalls, 1);
    expect(provider.isLoading, isFalse);
    expect(provider.areHubsLoading, isFalse);
    expect(provider.onDeck.map((i) => i.id), ['a']);
    expect(provider.hubs.map((h) => h.id), ['hub-1']);
  });

  // A pass in which zero servers succeeded is never authoritative: it must
  // not wipe existing content, and it may only commit "loaded, empty" when
  // the failure is settled (no cancellations, binder not running). The
  // sign-in empty-flash regression: a rebind tore down the client mid-fetch,
  // the aborted pass committed loaded-empty, and the screen flashed
  // "no content available" until the follow-up load landed.

  test('zero-success pass with cancellations stays loading instead of committing empty', () async {
    aggregation.onDeckSucceededServerIds = const {};
    aggregation.hubSucceededServerIds = const {};
    aggregation.onDeckCancelledServerIds = const {'server_1'};
    aggregation.hubCancelledServerIds = const {'server_1'};

    await provider.load();

    expect(provider.isLoading, isTrue);
    expect(provider.areHubsLoading, isTrue);
    expect(provider.errorMessage, isNull);
    expect(provider.loadGeneration, 0);

    // The guaranteed follow-up load lands the real content.
    aggregation.onDeckSucceededServerIds = null;
    aggregation.hubSucceededServerIds = null;
    aggregation.onDeckCancelledServerIds = const {};
    aggregation.hubCancelledServerIds = const {};
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();

    expect(provider.onDeck.map((i) => i.id), ['a']);
    expect(provider.hubs.map((h) => h.id), ['hub-1']);
    expect(provider.isLoading, isFalse);
    expect(provider.areHubsLoading, isFalse);
  });

  test('zero-success pass during profile binding stays loading (no cancellations)', () async {
    // A bind that starts mid-pass: every fetch failed while the binder was
    // wiring servers, with no cancellation marker.
    final gate = Completer<void>();
    aggregation.onDeckGate = gate.future;
    aggregation.hubGate = gate.future;
    aggregation.onDeckStarted = Completer<void>();
    aggregation.onDeckSucceededServerIds = const {};
    aggregation.hubSucceededServerIds = const {};

    final pass = provider.load();
    await aggregation.onDeckStarted!.future;
    isBinding = true;
    gate.complete();
    await pass;

    expect(provider.isLoading, isTrue);
    expect(provider.areHubsLoading, isTrue);
    expect(provider.errorMessage, isNull);
  });

  test('settled zero-success pass with no prior content commits loaded-empty', () async {
    // Locks the no-eternal-spinner constraint: a genuinely dead server
    // outside any disruption window keeps today's empty state.
    aggregation.onDeckSucceededServerIds = const {};
    aggregation.hubSucceededServerIds = const {};

    await provider.load();

    expect(provider.isLoading, isFalse);
    expect(provider.areHubsLoading, isFalse);
    expect(provider.onDeck, isEmpty);
    expect(provider.hubs, isEmpty);
    expect(provider.errorMessage, isNull);
  });

  test('totally failed refresh keeps previous content instead of wiping it', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    final generationBefore = provider.loadGeneration;

    aggregation.onDeckSucceededServerIds = const {};
    aggregation.hubSucceededServerIds = const {};
    aggregation.onDeckResult = () => const [];
    aggregation.hubsResult = () => const [];
    await provider.load();

    expect(provider.onDeck.map((i) => i.id), ['a']);
    expect(provider.hubs.map((h) => h.id), ['hub-1']);
    expect(provider.isLoading, isFalse);
    expect(provider.areHubsLoading, isFalse);
    // No new data: a failed pass must not reset the hero carousel.
    expect(provider.loadGeneration, generationBefore);

    // The kept content does not count as covering the failed servers — the
    // next status emission refetches them.
    aggregation.onDeckSucceededServerIds = null;
    aggregation.hubSucceededServerIds = null;
    aggregation.onDeckResult = () => [_item('b')];
    final callsBefore = aggregation.onDeckCalls;
    await provider.syncToOnlineServers({'server_1'});
    expect(aggregation.onDeckCalls, greaterThan(callsBefore));
  });

  group('manual refresh reports what actually happened (#1829)', () {
    test('a zero-success refresh reports failure while keeping the rows visible', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      await provider.load();

      aggregation.onDeckSucceededServerIds = const {};
      aggregation.hubSucceededServerIds = const {};
      aggregation.onDeckFailedServerIds = const {'server_1'};
      aggregation.hubFailedServerIds = const {'server_1'};
      aggregation.onDeckResult = () => const [];
      aggregation.hubsResult = () => const [];

      expect(await provider.refreshNow(), DiscoverRefreshOutcome.failed);
      // Retained content still renders: the error is surfaced by the caller as
      // a snackbar, never by blanking the screen.
      expect(provider.onDeck.map((i) => i.id), ['a']);
      expect(provider.hubs.map((h) => h.id), ['hub-1']);
      expect(provider.errorMessage, isNull);
    });

    test('a partly failed refresh is degraded, not a success', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      await provider.load();

      aggregation.hubFailedServerIds = const {'server_2'};
      expect(await provider.refreshNow(), DiscoverRefreshOutcome.degraded);
    });

    test('a cancelled refresh is not reported as a failure', () async {
      aggregation.onDeckSucceededServerIds = const {};
      aggregation.hubSucceededServerIds = const {};
      aggregation.onDeckCancelledServerIds = const {'server_1'};
      aggregation.hubCancelledServerIds = const {'server_1'};

      expect(await provider.refreshNow(), DiscoverRefreshOutcome.cancelled);
    });

    test('a fully successful refresh reports success', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];

      expect(await provider.refreshNow(), DiscoverRefreshOutcome.refreshed);
    });

    test('a server that failed one leg stays eligible for retry', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      // Succeeded and failed are unions, so one server can appear in both;
      // loaded ids must exclude it or syncToOnlineServers never retries.
      aggregation.hubFailedServerIds = const {'server_1'};
      await provider.load();

      final callsBefore = aggregation.hubCalls;
      await provider.syncToOnlineServers({'server_1'});
      expect(aggregation.hubCalls, greaterThan(callsBefore));
    });

    test('a zero-success background refresh retains rows and stays silent', () async {
      aggregation.onDeckResult = () => [_item('a')];
      await provider.load();

      aggregation.onDeckSucceededServerIds = const {};
      aggregation.onDeckFailedServerIds = const {'server_1'};
      aggregation.onDeckResult = () => const [];
      await provider.refreshContinueWatching();

      // Previously this wiped the row outright.
      expect(provider.onDeck.map((i) => i.id), ['a']);
      expect(provider.errorMessage, isNull);
      expect(provider.isLoading, isFalse);
    });
  });

  test('a disrupted half is independent: on-deck commits while hubs stay loading', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubSucceededServerIds = const {};
    aggregation.hubCancelledServerIds = const {'server_1'};

    await provider.load();

    expect(provider.isLoading, isFalse);
    expect(provider.onDeck.map((i) => i.id), ['a']);
    expect(provider.areHubsLoading, isTrue);
    expect(provider.hubs, isEmpty);
  });

  test('updateItem qualifies same bare ids by source server without fan-out', () async {
    final serverOneItem = _item('shared-id', serverId: 'server_1').copyWith(title: 'Server One Original');
    final serverTwoItem = _item('shared-id', serverId: 'server_2').copyWith(title: 'Server Two Original');
    final serverTwoClient = _FakeClient(serverIdValue: 'server_2', serverNameValue: 'Server Two');
    manager.debugRegisterClientForTesting(serverTwoClient);

    aggregation.hubsResult = () => [
      _hub('hub-1', serverId: 'server_1', items: [serverOneItem]),
      _hub('hub-2', serverId: 'server_2', items: [serverTwoItem]),
    ];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;
    final source = provider.hubs
        .expand((hub) => hub.items)
        .singleWhere((item) => item.globalKey == serverTwoItem.globalKey);
    final updated = serverTwoItem.copyWith(title: 'Server Two Refreshed');
    serverTwoClient.itemResult = updated;

    await provider.updateItem(source);

    // The old bare-id aggregation path fetched every server. The source item
    // must instead select one client and leave both full-list fetch surfaces
    // untouched.
    expect(client.fetchedItemIds, isEmpty);
    expect(serverTwoClient.fetchedItemIds, ['shared-id']);
    expect(aggregation.onDeckCalls, onDeckCallsBefore);
    expect(aggregation.hubCalls, hubCallsBefore);

    final hubItemsByKey = {for (final item in provider.hubs.expand((hub) => hub.items)) item.globalKey: item};
    expect(hubItemsByKey[serverOneItem.globalKey], same(serverOneItem));
    expect(hubItemsByKey[serverTwoItem.globalKey], same(updated));
  });

  group('updateItem on a Continue Watching row (#2950)', () {
    // Plex's full metadata carries the season poster; an older server's
    // Continue Watching row does not, so a spliced copy changes the artwork.
    final row = _item('ep-1', parentId: 'season-1', grandparentId: 'show-1');
    final fullMetadata = row.copyWith(parentThumbPath: '/library/metadata/season-1/thumb/1');

    test('reconciles through the on-deck fetch instead of splicing item metadata', () async {
      aggregation.onDeckResult = () => [row];
      await provider.load();
      final onDeckCallsBefore = aggregation.onDeckCalls;
      final hubCallsBefore = aggregation.hubCalls;
      client.itemResult = fullMetadata;
      // An in-place edit (rating, tags) surfaces through the refetched row.
      aggregation.onDeckResult = () => [row.copyWith(title: 'Edited')];

      await provider.updateItem(provider.onDeck.single);

      expect(client.fetchedItemIds, isEmpty);
      expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);
      expect(aggregation.hubCalls, hubCallsBefore);
      expect(provider.onDeck.single.title, 'Edited');
      expect(provider.onDeck.single.parentThumbPath, isNull);
    });

    test('leaves the row alone while still refreshing an ordinary hub holding the same item', () async {
      aggregation.onDeckResult = () => [row];
      aggregation.hubsResult = () => [
        _hub('recent', items: [row]),
      ];
      await provider.load();
      client.itemResult = fullMetadata;

      await provider.updateItem(provider.onDeck.single);

      expect(client.fetchedItemIds, ['ep-1']);
      expect(provider.onDeck.single.parentThumbPath, isNull);
      expect(provider.hubs.single.items.single, same(fullMetadata));
    });
  });

  test('syncToOnlineServers reloads for mid-session connects only', () async {
    aggregation.onDeckResult = () => [_item('a')];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;

    // Same server set → already covered, no fetch.
    await provider.syncToOnlineServers({'server_1'});
    expect(aggregation.onDeckCalls, onDeckCallsBefore);

    // New server mid-session → one delta fetch scoped to it.
    await provider.syncToOnlineServers({'server_1', 'server_2'});
    expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);

    // During profile binding the startup priming owns loading — waves are
    // ignored so the hub fan-out doesn't run once per wave.
    isBinding = true;
    await provider.syncToOnlineServers({'server_1', 'server_2', 'server_3'});
    expect(aggregation.onDeckCalls, onDeckCallsBefore + 1);
  });

  test('mid-session connect delta-fetches only the new server and merges', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    final generationBefore = provider.loadGeneration;

    aggregation.onDeckResult = () => [_item('b', serverId: 'server_2')];
    aggregation.hubsResult = () => [_hub('hub-2', serverId: 'server_2')];
    await provider.syncToOnlineServers({'server_1', 'server_2'});

    // The fetch fanned out to the new server only…
    expect(aggregation.lastOnDeckServerIds, {'server_2'});
    expect(aggregation.lastHubsServerIds, {'server_2'});
    // …and merged into the loaded state instead of replacing it.
    expect(provider.onDeck.map((i) => i.id), containsAll(['a', 'b']));
    expect(provider.hubs.map((h) => h.id), containsAll(['hub-1', 'hub-2']));
    // A delta behaves like a background refresh: no hero carousel reset.
    expect(provider.loadGeneration, generationBefore);

    // Already merged → the next emission with the same set is a no-op.
    final callsAfterDelta = aggregation.onDeckCalls;
    await provider.syncToOnlineServers({'server_1', 'server_2'});
    expect(aggregation.onDeckCalls, callsAfterDelta);
  });

  test('online-server deltas arriving mid-pass are unioned into one trailing pass', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    final gate = Completer<void>();
    aggregation.onDeckGate = gate.future;
    aggregation.hubGate = gate.future;
    aggregation.onDeckStarted = Completer<void>();
    aggregation.hubStarted = Completer<void>();
    aggregation.onDeckResult = () => [_item('new', serverId: 'server_2')];
    aggregation.hubsResult = () => [_hub('new-hub', serverId: 'server_2')];

    final firstDelta = provider.syncToOnlineServers({'server_1', 'server_2'});
    await Future.wait([aggregation.onDeckStarted!.future, aggregation.hubStarted!.future]);
    final trailingDelta = provider.syncToOnlineServers({'server_1', 'server_2', 'server_3'});

    gate.complete();
    await Future.wait([firstDelta, trailingDelta]);

    expect(aggregation.onDeckCalls, onDeckCallsBefore + 2);
    expect(aggregation.hubCalls, hubCallsBefore + 2);
    expect(aggregation.lastOnDeckServerIds, {'server_3'});
    expect(aggregation.lastHubsServerIds, {'server_3'});
  });

  test('full load partial hub failure retries hubs without refetching continue watching', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => const [];
    aggregation.hubSucceededServerIds = const {};
    await provider.load();
    final onDeckCallsBefore = aggregation.onDeckCalls;
    final hubCallsBefore = aggregation.hubCalls;

    aggregation.hubsResult = () => [_hub('hub-1')];
    aggregation.hubSucceededServerIds = const {'server_1'};
    await provider.syncToOnlineServers({'server_1'});

    expect(aggregation.onDeckCalls, onDeckCallsBefore);
    expect(aggregation.hubCalls, hubCallsBefore + 1);
    expect(aggregation.lastHubsServerIds, {'server_1'});
    expect(provider.hubs.map((h) => h.id), ['hub-1']);
  });

  test('delta partial hub failure retries only the missing surface', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();

    aggregation.onDeckResult = () => [_item('b', serverId: 'server_2')];
    aggregation.hubsResult = () => const [];
    aggregation.hubSucceededServerIds = const {};
    await provider.syncToOnlineServers({'server_1', 'server_2'});
    final onDeckCallsAfterPartial = aggregation.onDeckCalls;
    final hubCallsAfterPartial = aggregation.hubCalls;

    aggregation.hubsResult = () => [_hub('hub-2', serverId: 'server_2')];
    aggregation.hubSucceededServerIds = const {'server_2'};
    await provider.syncToOnlineServers({'server_1', 'server_2'});

    expect(aggregation.onDeckCalls, onDeckCallsAfterPartial);
    expect(aggregation.hubCalls, hubCallsAfterPartial + 1);
    expect(aggregation.lastHubsServerIds, {'server_2'});
    expect(provider.onDeck.map((i) => i.id), containsAll(['a', 'b']));
    expect(provider.hubs.map((h) => h.id), containsAll(['hub-1', 'hub-2']));
  });

  test('delta failure keeps the loaded state and retries on the next emission', () async {
    aggregation.onDeckResult = () => [_item('a')];
    aggregation.hubsResult = () => [_hub('hub-1')];
    await provider.load();
    final callsBefore = aggregation.onDeckCalls;

    aggregation.onDeckResult = () => throw Exception('flaky connect');
    await provider.syncToOnlineServers({'server_1', 'server_2'});
    expect(provider.onDeck.map((i) => i.id), ['a']);
    expect(provider.errorMessage, isNull);
    expect(provider.isLoading, isFalse);

    // The failed id was not marked loaded, so the next emission retries it.
    aggregation.onDeckResult = () => [_item('b', serverId: 'server_2')];
    await provider.syncToOnlineServers({'server_1', 'server_2'});
    expect(aggregation.onDeckCalls, callsBefore + 2);
    expect(provider.onDeck.map((i) => i.id), containsAll(['a', 'b']));
  });

  test('dispose unregisters the online-servers listener', () {
    final before = multiServer.onlineServersListenerCount;
    final extra = DiscoverProvider(
      multiServer,
      hiddenLibraries,
      libraries,
      profileId: 'profile-a',
      isProfileBinding: () => isBinding,
    );
    expect(multiServer.onlineServersListenerCount, before + 1);

    extra.dispose();
    expect(multiServer.onlineServersListenerCount, before);
  });

  test('loadGeneration bumps only when a pass lands first content', () async {
    aggregation.onDeckResult = () => [_item('a')];
    final initial = provider.loadGeneration;

    await provider.load();
    expect(provider.loadGeneration, initial + 1, reason: 'initial load resets the hero');

    await provider.refreshContinueWatching();
    expect(provider.loadGeneration, initial + 1);

    // A background full pass with existing content swaps silently: no hero
    // reset, no focus steal, even when the list content changed.
    aggregation.onDeckResult = () => [_item('b')];
    await provider.load();
    expect(provider.loadGeneration, initial + 1, reason: 'refetch with existing content is silent');

    // Content drains, then returns: the recovery pass is fresh content again.
    aggregation.onDeckResult = () => const [];
    await provider.load();
    expect(provider.loadGeneration, initial + 1);
    aggregation.onDeckResult = () => [_item('c')];
    await provider.load();
    expect(provider.loadGeneration, initial + 2, reason: 'recovery from empty resets the hero');
  });

  group('refreshIfStale (#1646)', () {
    test('fresh hubs skip the reload; stale hubs run one full pass', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      await provider.load();

      // Exactly staleAfter old is still fresh; staleness requires *older*.
      currentTime = currentTime.add(DiscoverProvider.staleAfter);
      expect(provider.refreshIfStale(), isFalse);
      await pumpEventQueue();
      expect(aggregation.hubCalls, 1);
      expect(aggregation.onDeckCalls, 1);

      currentTime = currentTime.add(const Duration(seconds: 1));
      expect(provider.refreshIfStale(), isTrue);
      await pumpEventQueue();
      expect(aggregation.hubCalls, 2);
      expect(aggregation.onDeckCalls, 2);
    });

    test('a hub list that never committed is not stale', () async {
      // Initial load, error retry, and reconnect are owned by other hooks;
      // the staleness check must not turn every tab-shown into a retry loop.
      currentTime = currentTime.add(const Duration(hours: 1));
      expect(provider.refreshIfStale(), isFalse);
      await pumpEventQueue();
      expect(aggregation.hubCalls, 0);
      expect(aggregation.onDeckCalls, 0);
    });

    test('reports busy during an in-flight pass without queueing a trailing one', () async {
      final gate = Completer<void>();
      aggregation.hubGate = gate.future;
      aggregation.hubStarted = Completer<void>();
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];

      final first = provider.load();
      await aggregation.hubStarted!.future;
      currentTime = currentTime.add(const Duration(hours: 1));
      expect(provider.refreshIfStale(), isTrue);

      gate.complete();
      await first;
      await pumpEventQueue();
      expect(aggregation.hubCalls, 1, reason: 'a busy refreshIfStale must not queue a duplicate pass (#1784)');
    });

    test('stale hubs behind a busy delta pass still queue the full reload', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      await provider.load();
      expect(aggregation.hubCalls, 1);

      currentTime = currentTime.add(const Duration(minutes: 16));
      // A newly-online server's delta merge is in flight. It never refetches
      // the already-loaded servers' hubs, so it must not satisfy staleness.
      final gate = Completer<void>();
      aggregation.hubGate = gate.future;
      aggregation.hubStarted = Completer<void>();
      final delta = provider.syncToOnlineServers(const {'server_1', 'server_2'});
      await aggregation.hubStarted!.future;

      expect(provider.refreshIfStale(), isTrue, reason: 'stale hubs queue the full pass behind the delta');
      gate.complete();
      await delta;
      await pumpEventQueue();
      expect(aggregation.hubCalls, 3, reason: 'the queued full pass refetched the stale hubs');
    });

    test('a pass that kept the previous hubs stays stale and retries', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      await provider.load();

      currentTime = currentTime.add(const Duration(minutes: 16));
      aggregation.hubSucceededServerIds = {};
      aggregation.hubFailedServerIds = {'server_1'};
      expect(provider.refreshIfStale(), isTrue);
      await pumpEventQueue();
      expect(aggregation.hubCalls, 2);
      expect(provider.hubs.map((h) => h.id), ['hub-1'], reason: 'an all-failed hub pass keeps the previous hubs');

      // The kept-previous pass did not stamp freshness, so the next check retries.
      aggregation.hubSucceededServerIds = null;
      aggregation.hubFailedServerIds = const {};
      expect(provider.refreshIfStale(), isTrue);
      await pumpEventQueue();
      expect(aggregation.hubCalls, 3);
    });
  });

  group('server push refresh (#1646)', () {
    DiscoverProvider pushProvider({bool Function()? isRefreshBlocked, Duration cooldown = Duration.zero}) {
      final scoped = DiscoverProvider(
        multiServer,
        hiddenLibraries,
        libraries,
        profileId: 'profile-a',
        isProfileBinding: () => isBinding,
        now: () => currentTime,
        isRefreshBlocked: isRefreshBlocked,
        libraryEventDebounce: const Duration(milliseconds: 40),
        libraryEventBlockedRetry: const Duration(milliseconds: 40),
        libraryEventCooldown: cooldown,
      );
      addTearDown(() {
        if (!scoped.isDisposed) scoped.dispose();
      });
      return scoped;
    }

    Future<void> settle() => Future<void>.delayed(const Duration(milliseconds: 120));

    test('a sustained event stream is rate-limited to the cooldown', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      final scoped = pushProvider(cooldown: const Duration(milliseconds: 500));
      await scoped.load();
      expect(aggregation.hubCalls, 1);

      // The committed load credited the cooldown, so a push landing right
      // after it defers to the trailing edge instead of refetching content
      // the provider just committed.
      LibraryContentNotifier().notifyChanged(LibraryChangeEvent(serverId: ServerId('server_1'), itemsAdded: true));
      await settle();
      expect(aggregation.hubCalls, 1, reason: 'a just-committed pull pass absorbs the immediate push pass');
      await Future<void>.delayed(const Duration(milliseconds: 700));
      expect(aggregation.hubCalls, 2, reason: 'the change still lands as the trailing pass');

      // Quiet period: the trailing pass's own window expires with nothing
      // latched, so the stream stays at two passes.
      await Future<void>.delayed(const Duration(milliseconds: 700));
      expect(aggregation.hubCalls, 2, reason: 'no further passes without new events');

      // A burst after a quiet period refreshes promptly and coalesces.
      for (var i = 0; i < 3; i++) {
        LibraryContentNotifier().notifyChanged(LibraryChangeEvent(serverId: ServerId('server_1'), itemsAdded: true));
      }
      await settle();
      expect(aggregation.hubCalls, 3, reason: 'the first burst after a quiet period runs one prompt pass');

      // A bulk import keeps emitting: events inside the fresh window latch
      // one trailing pass instead of fanning out per batch.
      for (var i = 0; i < 3; i++) {
        LibraryContentNotifier().notifyChanged(LibraryChangeEvent(serverId: ServerId('server_1'), itemsAdded: true));
      }
      await settle();
      expect(aggregation.hubCalls, 3, reason: 'events inside the cooldown must not fan out');
      await Future<void>.delayed(const Duration(milliseconds: 700));
      expect(aggregation.hubCalls, 4, reason: 'exactly one trailing pass once the cooldown expires');
    });

    test('a change event runs one debounced full pass; a burst coalesces', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      final scoped = pushProvider();
      await scoped.load();
      expect(aggregation.hubCalls, 1);

      // Three servers reporting in quick succession collapse into one pass.
      for (var i = 0; i < 3; i++) {
        LibraryContentNotifier().notifyChanged(LibraryChangeEvent(serverId: ServerId('server_$i'), itemsAdded: true));
      }
      await settle();
      expect(aggregation.hubCalls, 2);
      expect(aggregation.onDeckCalls, 2);
    });

    test('an event with no changes is ignored', () async {
      aggregation.onDeckResult = () => [_item('a')];
      final scoped = pushProvider();
      await scoped.load();
      final hubCallsBefore = aggregation.hubCalls;

      LibraryContentNotifier().notifyChanged(LibraryChangeEvent(serverId: ServerId('server_1')));
      await settle();
      expect(aggregation.hubCalls, hubCallsBefore);
    });

    test('active playback defers the refresh until it ends', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      var playbackActive = true;
      final scoped = pushProvider(isRefreshBlocked: () => playbackActive);
      await scoped.load();
      expect(aggregation.hubCalls, 1);

      LibraryContentNotifier().notifyChanged(LibraryChangeEvent(serverId: ServerId('server_1'), itemsAdded: true));
      await settle();
      expect(aggregation.hubCalls, 1, reason: 'the playback path must stay quiet');

      playbackActive = false;
      await settle();
      expect(aggregation.hubCalls, 2, reason: 'the deferred refresh runs once playback ends');
    });

    test('dispose cancels the pending push refresh', () async {
      aggregation.onDeckResult = () => [_item('a')];
      aggregation.hubsResult = () => [_hub('hub-1')];
      final scoped = pushProvider();
      await scoped.load();

      LibraryContentNotifier().notifyChanged(LibraryChangeEvent(serverId: ServerId('server_1'), itemsAdded: true));
      scoped.dispose();
      await settle();
      expect(aggregation.hubCalls, 1);
    });
  });
}
