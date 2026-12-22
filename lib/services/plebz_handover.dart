import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:isolate';
import 'dart:math';

import 'package:cryptography/cryptography.dart';
import 'package:flutter/foundation.dart' show visibleForTesting;
import 'package:package_info_plus/package_info_plus.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart' show SharedPreferencesWithCache;

import '../database/app_database.dart';
import '../utils/app_logger.dart';
import 'base_shared_preferences_service.dart';
import 'credential_vault.dart';
import 'plebz_prefs.dart';
import 'plebz_update_service.dart';
import 'sensitive_prefs.dart';
import 'vault_key_wrap.dart';

/// Keeps a copy of the setup in the app's own folder, for a later version
/// that stores things differently: every preference, the servers and the
/// profiles, in one JSON file that needs neither the preference store nor the
/// credential vault to be read.
///
/// Written at every start and again right before an update is installed. The
/// file has two halves of the same shape:
///
/// * `data`: readable, without a single credential. A server's token is blank
///   and a preference that holds one is missing.
/// * `sealed`: the entries `data` left blank or out, whole. AES-256-GCM under
///   a key made for this file, which stands beside it wrapped by the Android
///   Keystore ([VaultKeyWrap], the vault's own alias). Null where the Keystore
///   cannot be used: credentials never go into the file in the open.
///
/// The downloads are not in it: their rows hold no credentials and are read
/// from the database, where they and the files stay.
abstract final class PlebzHandover {
  static const String fileName = 'plebz_handover.json';
  static const String format = 'plebz-handover';
  static const int version = 1;

  /// The Keystore key `VaultKeyChannel.kt` wraps with.
  static const String keyAlias = 'plebz_vault_wrap_v1';

  static const _protectedMark = 'enc:v1:';
  static final AesGcm _cipher = AesGcm.with256bits();

  static AppDatabase? _database;
  static Future<bool> _last = Future.value(false);

  /// Hands over the database to copy from, and writes the first copy once the
  /// start is through. Android only: nowhere else does the app move on.
  static void start(AppDatabase database, {Duration delay = const Duration(seconds: 8)}) {
    if (!Platform.isAndroid) return;
    _database = database;
    Timer(delay, () => unawaited(refresh()));
  }

  /// Writes the copy anew. Never throws, and does nothing before [start]: an
  /// app that cannot write it runs, and updates, all the same. True once the
  /// copy on disk is the setup of this moment.
  static Future<bool> refresh() {
    final database = _database;
    if (database == null) return Future.value(false);
    return _last = _last.then((_) async {
      try {
        final info = await PackageInfo.fromPlatform();
        final written = await write(
          database: database,
          prefs: await BaseSharedPreferencesService.sharedCache(),
          directory: await getApplicationSupportDirectory(),
          appVersion: info.version,
          build: PlebzUpdateService.buildFromVersionCode(int.tryParse(info.buildNumber) ?? 0),
        );
        appLogger.i('Handover: ${written ? 'written' : 'kept as it was, the Keystore is not answering'}');
        return written;
      } catch (error) {
        // The type alone: a parser's message can quote what it was reading.
        appLogger.w('Handover: could not be written (${error.runtimeType})');
        return false;
      }
    });
  }

  /// Whether the next Plebz would find the whole setup: the copy written anew
  /// just now and read back from the disk, its credentials opened. What the
  /// update to Plebz 2 waits for. Never throws.
  static Future<bool> ready({Duration limit = const Duration(seconds: 20)}) async {
    try {
      return await () async {
        if (!await refresh()) return false;
        return isReadable(
          prefs: await BaseSharedPreferencesService.sharedCache(),
          directory: await getApplicationSupportDirectory(),
        );
      }().timeout(limit);
    } catch (error) {
      appLogger.w('Handover: could not be checked (${error.runtimeType})');
      return false;
    }
  }

  /// Whether the file in [directory] opens the way the next Plebz opens it.
  ///
  /// Without a sealed half it passes only where the vault's own key lies
  /// unwrapped too: the device has no Keystore to speak of, and the next Plebz
  /// reads the vault itself. With a wrapped one the Keystore works here, and
  /// the half is missing for now only.
  @visibleForTesting
  static Future<bool> isReadable({required SharedPreferencesWithCache prefs, required Directory directory}) async {
    try {
      final path = p.join(directory.path, fileName);
      final stored = await Isolate.run(() => jsonDecode(File(path).readAsStringSync()));
      if (stored is! Map || stored['format'] != format || stored['version'] != version) return false;
      final data = stored['data'];
      if (data is! Map || data['prefs'] is! Map || data['connections'] is! List) return false;
      final sealed = stored['sealed'];
      if (sealed == null) return !CredentialVault.isKeyWrapped(prefs);
      if (sealed is! Map) return false;
      List<int> field(String name) => base64Decode(sealed[name] as String);
      final clear = await _cipher.decrypt(
        SecretBox(field('data'), nonce: field('nonce'), mac: Mac(field('mac'))),
        secretKey: SecretKey(await VaultKeyWrap.unwrap(field('key'))),
      );
      final secret = jsonDecode(utf8.decode(clear));
      return secret is Map && secret['connections'] is List;
    } catch (error) {
      appLogger.w('Handover: the copy does not open (${error.runtimeType})');
      return false;
    }
  }

  /// Writes the file into [directory]. False when the credentials are out of
  /// reach for now and a file that has them is there already: that one stays,
  /// and the next start tries again.
  @visibleForTesting
  static Future<bool> write({
    required AppDatabase database,
    required SharedPreferencesWithCache prefs,
    required Directory directory,
    required String appVersion,
    required int build,
  }) async {
    final file = File(p.join(directory.path, fileName));
    final (:open, :secret) = await collect(database, prefs);
    final sealed = secret == null ? null : await _seal(secret);
    if (sealed == null && await _hasCredentials(file)) return false;
    final envelope = <String, Object?>{
      'format': format,
      'version': version,
      'appVersion': appVersion,
      'build': build,
      'writtenAt': DateTime.now().millisecondsSinceEpoch,
      'data': open,
      'sealed': sealed,
    };
    final path = file.path;
    // Off the interface's isolate: with a long channel list this is a
    // megabyte, and a slow box would drop frames over it.
    await Isolate.run(() => _writeWhole(path, envelope));
    return true;
  }

  /// Beside the old file first, then in its place: a copy cut short by a
  /// power cut never replaces a good one.
  static void _writeWhole(String path, Map<String, Object?> envelope) {
    final part = File('$path.part');
    part.parent.createSync(recursive: true);
    part.writeAsStringSync(jsonEncode(envelope), flush: true);
    part.renameSync(path);
  }

  static Future<bool> _hasCredentials(File file) async {
    try {
      final stored = jsonDecode(await file.readAsString());
      return stored is Map && stored['sealed'] is Map;
    } catch (_) {
      return false;
    }
  }

  /// The setup in its two halves; [secret] is null when the vault cannot be
  /// opened for now, which must not pass for "no credentials".
  @visibleForTesting
  static Future<({Map<String, Object?> open, Map<String, Object?>? secret})> collect(
    AppDatabase database,
    SharedPreferencesWithCache prefs,
  ) async {
    final reachable = await CredentialVault.isReachable();
    final openPrefs = <String, Object?>{};
    final secretPrefs = <String, Object?>{};
    for (final key in prefs.keys) {
      // Of no use without this app, and the one value that opens all others.
      if (key == credentialVaultKeyPref) continue;
      final value = prefs.get(key);
      final type = _typeOf(value);
      if (type == null) continue;
      if (!_holdsCredential(key, value)) {
        openPrefs[key] = {'type': type, 'value': value};
      } else if (reachable) {
        secretPrefs[key] = {'type': type, 'value': value is String ? await _opened(value) : value};
      }
    }

    final openConnections = <Object?>[];
    final secretConnections = <Object?>[];
    for (final row in await _rows(database, 'connections')) {
      final config = _decoded(row['config_json']);
      openConnections.add({...row, 'config_json': jsonEncode(_withoutTokens(config))});
      if (reachable) secretConnections.add({...row, 'config_json': jsonEncode(await _openedTree(config))});
    }

    final openRows = <Object?>[];
    final secretRows = <Object?>[];
    for (final row in await _rows(database, 'profile_connections')) {
      final token = row['user_token'];
      openRows.add({...row, 'user_token': ''});
      if (reachable && token is String && token.isNotEmpty) {
        secretRows.add({...row, 'user_token': await _opened(token)});
      }
    }

    return (
      open: {
        'prefs': openPrefs,
        'connections': openConnections,
        'profiles': await _rows(database, 'profiles'),
        'profileConnections': openRows,
      },
      secret: reachable
          ? {'prefs': secretPrefs, 'connections': secretConnections, 'profileConnections': secretRows}
          : null,
    );
  }

  static Future<List<Map<String, Object?>>> _rows(AppDatabase database, String table) async => [
    for (final row in await database.customSelect('SELECT * FROM $table').get()) Map<String, Object?>.of(row.data),
  ];

  static String? _typeOf(Object? value) => switch (value) {
    bool() => 'bool',
    int() => 'int',
    // JSON knows no infinity, and neither does a setting.
    double() => value.isFinite ? 'double' : null,
    String() => 'string',
    List<String>() => 'stringList',
    _ => null,
  };

  static bool _holdsCredential(String key, Object? value) =>
      isSensitivePrefKey(key) ||
      key == PlebzPrefs.tmdbApiKey.key ||
      (value is String && value.contains(_protectedMark)) ||
      (value is List<String> && value.any((entry) => entry.contains(_protectedMark)));

  static Object? _decoded(Object? json) {
    try {
      return json is String ? jsonDecode(json) : null;
    } on FormatException {
      return null;
    }
  }

  /// [value] with every token blank, whatever the backend calls it.
  static Object? _withoutTokens(Object? value) => switch (value) {
    Map() => {
      for (final MapEntry(:key, value: field) in value.entries)
        key as String: key.toLowerCase().endsWith('token') && field is String ? '' : _withoutTokens(field),
    },
    List() => [for (final entry in value) _withoutTokens(entry)],
    String() when value.contains(_protectedMark) => '',
    _ => value,
  };

  /// [value] with every sealed string opened. One the vault cannot open is
  /// lost and becomes blank, which reads as "sign in again".
  static Future<Object?> _openedTree(Object? value) async => switch (value) {
    Map() => {for (final MapEntry(:key, value: field) in value.entries) key as String: await _openedTree(field)},
    List() => [for (final entry in value) await _openedTree(entry)],
    String() => await _opened(value),
    _ => value,
  };

  /// A sealed string opened, also inside JSON kept as a string.
  static Future<String> _opened(String value) async {
    if (CredentialVault.isProtected(value)) return await CredentialVault.reveal(value) ?? '';
    if (!value.contains(_protectedMark)) return value;
    final tree = _decoded(value);
    return tree == null || tree is String ? '' : jsonEncode(await _openedTree(tree));
  }

  static Future<Map<String, Object?>?> _seal(Map<String, Object?> secret) async {
    final random = Random.secure();
    final key = List<int>.generate(32, (_) => random.nextInt(256));
    final wrapped = await VaultKeyWrap.wrapVerified(key);
    if (wrapped == null) return null;
    final box = await _cipher.encrypt(utf8.encode(jsonEncode(secret)), secretKey: SecretKey(key));
    return {
      'cipher': 'AES-256-GCM',
      'keyAlias': keyAlias,
      'key': base64Encode(wrapped),
      'nonce': base64Encode(box.nonce),
      'data': base64Encode(box.cipherText),
      'mac': base64Encode(box.mac.bytes),
    };
  }
}
