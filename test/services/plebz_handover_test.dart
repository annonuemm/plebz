import 'dart:convert';
import 'dart:io';

import 'package:cryptography/cryptography.dart';
import 'package:drift/drift.dart' show Value;
import 'package:drift/native.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:path/path.dart' as p;
import 'package:plezy/database/app_database.dart';
import 'package:plezy/services/base_shared_preferences_service.dart';
import 'package:plezy/services/credential_vault.dart';
import 'package:plezy/services/plebz_handover.dart';
import 'package:plezy/services/plebz_prefs.dart';
import 'package:plezy/services/sensitive_prefs.dart';
import 'package:plezy/services/vault_key_wrap.dart';

import '../test_helpers/prefs.dart';

/// A stand-in Keystore: wraps by XOR, in the real layout (IV, key, tag).
class _FakeKeystore {
  String? failWith;

  Uint8List _xor(List<int> bytes) => Uint8List.fromList([for (final b in bytes) b ^ 0x5a]);

  Uint8List unwrap(Uint8List bytes) => _xor(bytes.sublist(12, bytes.length - 16));

  Future<Object?> handle(MethodCall call) async {
    if (failWith case final code?) throw PlatformException(code: code, message: 'fake');
    final bytes = call.arguments as Uint8List;
    return call.method == 'wrap'
        ? Uint8List.fromList([...List<int>.filled(12, 1), ..._xor(bytes), ...List<int>.filled(16, 2)])
        : unwrap(bytes);
  }
}

void main() {
  late _FakeKeystore keystore;
  late AppDatabase database;
  late Directory directory;

  setUp(() async {
    resetSharedPreferencesForTest();
    keystore = _FakeKeystore();
    VaultKeyWrap.debugSupported = true;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(
      VaultKeyWrap.channel,
      keystore.handle,
    );
    database = AppDatabase.forTesting(NativeDatabase.memory());
    directory = await Directory.systemTemp.createTemp('handover');
  });

  tearDown(() async {
    VaultKeyWrap.debugSupported = null;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(
      VaultKeyWrap.channel,
      null,
    );
    await database.close();
    await directory.delete(recursive: true);
  });

  File file() => File(p.join(directory.path, PlebzHandover.fileName));

  Future<bool> write() async => PlebzHandover.write(
    database: database,
    prefs: await BaseSharedPreferencesService.sharedCache(),
    directory: directory,
    appVersion: '9.9.9',
    build: 983,
  );

  Map<String, dynamic> stored() => jsonDecode(file().readAsStringSync()) as Map<String, dynamic>;

  /// What the next version does: unwrap the file's key, then open the half.
  Future<Map<String, dynamic>> opened() async {
    final sealed = stored()['sealed'] as Map<String, dynamic>;
    expect(sealed['keyAlias'], 'plebz_vault_wrap_v1');
    final key = keystore.unwrap(base64Decode(sealed['key'] as String));
    final clear = await AesGcm.with256bits().decrypt(
      SecretBox(
        base64Decode(sealed['data'] as String),
        nonce: base64Decode(sealed['nonce'] as String),
        mac: Mac(base64Decode(sealed['mac'] as String)),
      ),
      secretKey: SecretKey(key),
    );
    return jsonDecode(utf8.decode(clear)) as Map<String, dynamic>;
  }

  Future<void> fill() async {
    final prefs = await BaseSharedPreferencesService.sharedCache();
    await prefs.setBool('some_switch', true);
    await prefs.setInt('some_number', 7);
    await prefs.setDouble('some_scale', 1.5);
    await prefs.setStringList('some_list', ['a', 'b']);
    await prefs.setString('user_local-1_library_order', '["1","2"]');
    await prefs.setString('user_local-1_simkl_session', '{"access_token":"SIMKL-SECRET"}');
    await prefs.setString(PlebzPrefs.tmdbApiKey.key, 'TMDB-SECRET');
    await prefs.setString(
      'user_local-1_$iptvSourcesBaseKey',
      jsonEncode([
        {
          'id': 'x',
          'name': 'Panel',
          'password': await CredentialVault.protect('IPTV-SECRET'),
          'epg': [await CredentialVault.protect('GUIDE-SECRET')],
        },
      ]),
    );
    await database
        .into(database.connections)
        .insert(
          ConnectionsCompanion.insert(
            id: 'plex-1',
            kind: 'plex',
            displayName: 'Konto',
            configJson: jsonEncode({
              'accountToken': await CredentialVault.protect('PLEX-SECRET'),
              'servers': [
                // One from before tokens were sealed.
                {'name': 'Server', 'accessToken': 'SERVER-SECRET'},
              ],
            }),
            createdAt: 1,
          ),
        );
    await database
        .into(database.profiles)
        .insert(
          ProfilesCompanion.insert(id: 'local-1', kind: 'local', displayName: 'Kind', configJson: '{}', createdAt: 2),
        );
    await database
        .into(database.profileConnections)
        .insert(
          ProfileConnectionsCompanion.insert(
            profileId: 'local-1',
            connectionId: 'plex-1',
            userIdentifier: 'u1',
            userToken: Value(await CredentialVault.protect('USER-SECRET')),
          ),
        );
  }

  test('the readable half carries the setup and not one credential', () async {
    await fill();
    expect(await write(), isTrue);

    final raw = file().readAsStringSync();
    expect(raw, isNot(contains('SECRET')));
    expect(raw, isNot(contains('enc:v1:')));
    expect(raw, isNot(contains(credentialVaultKeyPref)));

    final envelope = stored();
    expect(envelope['format'], 'plebz-handover');
    expect(envelope['version'], 1);
    expect(envelope['build'], 983);
    final data = envelope['data'] as Map<String, dynamic>;
    final prefs = data['prefs'] as Map<String, dynamic>;
    expect(prefs['some_switch'], {'type': 'bool', 'value': true});
    expect(prefs['some_number'], {'type': 'int', 'value': 7});
    expect(prefs['some_scale'], {'type': 'double', 'value': 1.5});
    expect(prefs['some_list'], {
      'type': 'stringList',
      'value': ['a', 'b'],
    });
    expect(prefs['user_local-1_library_order'], {'type': 'string', 'value': '["1","2"]'});
    expect(((data['profiles'] as List).single as Map)['display_name'], 'Kind');
    final config = jsonDecode(((data['connections'] as List).single as Map)['config_json'] as String) as Map;
    expect(config['accountToken'], '');
    expect((config['servers'] as List).single, {'name': 'Server', 'accessToken': ''});
    expect(((data['profileConnections'] as List).single as Map)['user_token'], '');
  });

  test('the sealed half gives every credential back', () async {
    await fill();
    await write();

    final secret = await opened();
    final prefs = secret['prefs'] as Map<String, dynamic>;
    String value(String key) => (prefs[key] as Map)['value'] as String;
    expect(value('user_local-1_simkl_session'), '{"access_token":"SIMKL-SECRET"}');
    expect(value(PlebzPrefs.tmdbApiKey.key), 'TMDB-SECRET');
    expect((jsonDecode(value('user_local-1_$iptvSourcesBaseKey')) as List).single, {
      'id': 'x',
      'name': 'Panel',
      'password': 'IPTV-SECRET',
      'epg': ['GUIDE-SECRET'],
    });
    expect(prefs.containsKey(credentialVaultKeyPref), isFalse);
    final config = jsonDecode(((secret['connections'] as List).single as Map)['config_json'] as String) as Map;
    expect(config['accountToken'], 'PLEX-SECRET');
    expect((config['servers'] as List).single, {'name': 'Server', 'accessToken': 'SERVER-SECRET'});
    expect(((secret['profileConnections'] as List).single as Map)['user_token'], 'USER-SECRET');
  });

  test('a Keystore that refuses for now does not cost the credentials already kept', () async {
    await fill();
    await write();
    final before = file().readAsStringSync();

    keystore.failWith = 'UNAVAILABLE';
    CredentialVault.resetKeyForTesting();
    expect(await write(), isFalse);
    expect(file().readAsStringSync(), before);

    // The next start, with the Keystore back, writes again.
    keystore.failWith = null;
    CredentialVault.resetKeyForTesting();
    expect(await write(), isTrue);
    expect(jsonEncode(await opened()), contains('PLEX-SECRET'));
  });

  test('without a Keystore the rest is kept and no credential stands open', () async {
    VaultKeyWrap.debugSupported = false;
    await fill();
    expect(await write(), isTrue);

    expect(stored()['sealed'], isNull);
    expect(file().readAsStringSync(), isNot(contains('SECRET')));
    expect(((stored()['data'] as Map)['connections'] as List), hasLength(1));
    // Nothing better is there to protect: it is written anew each time.
    expect(await write(), isTrue);
  });

  test('a credential the vault cannot open is blank, the others travel', () async {
    await fill();
    final prefs = await BaseSharedPreferencesService.sharedCache();
    await prefs.setString('user_local-2_seerr_session', '{"url":"u","secret":"enc:v1:{}","cookie":"enc:v1:{}"}');
    await write();

    final sealed = (await opened())['prefs'] as Map<String, dynamic>;
    expect(jsonDecode((sealed['user_local-2_seerr_session'] as Map)['value'] as String), {
      'url': 'u',
      'secret': '',
      'cookie': '',
    });
    expect((sealed[PlebzPrefs.tmdbApiKey.key] as Map)['value'], 'TMDB-SECRET');
  });

  test('a damaged file is replaced and no half-written one is left', () async {
    file().writeAsStringSync('{"format":');
    await fill();
    expect(await write(), isTrue);
    expect(stored()['data'], isA<Map<String, dynamic>>());
    expect(directory.listSync(), hasLength(1));
  });

  group('whether the next Plebz could read it', () {
    Future<bool> readable() async =>
        PlebzHandover.isReadable(prefs: await BaseSharedPreferencesService.sharedCache(), directory: directory);

    test('a whole copy opens; none, a damaged or a foreign one does not', () async {
      await fill();
      expect(await readable(), isFalse, reason: 'nothing written yet');
      await write();
      expect(await readable(), isTrue);

      final whole = file().readAsStringSync();
      file().writeAsStringSync(whole.substring(0, whole.length ~/ 2));
      expect(await readable(), isFalse);
      file().writeAsStringSync(jsonEncode({...jsonDecode(whole) as Map<String, dynamic>, 'version': 2}));
      expect(await readable(), isFalse);
    });

    test('credentials that do not open are no copy', () async {
      await fill();
      await write();
      final envelope = stored();
      (envelope['sealed'] as Map)['mac'] = base64Encode(List<int>.filled(16, 0));
      file().writeAsStringSync(jsonEncode(envelope));
      expect(await readable(), isFalse);
    });

    test('a Keystore that refuses for now waits for the next try', () async {
      await fill();
      await write();
      keystore.failWith = 'UNAVAILABLE';
      expect(await readable(), isFalse);
      keystore.failWith = null;
      expect(await readable(), isTrue);
    });

    test('without the sealed half: fine without a Keystore, not where one works', () async {
      await fill();
      await write();
      file().writeAsStringSync(jsonEncode({...stored(), 'sealed': null}));
      expect(await readable(), isFalse, reason: 'the vault key is wrapped, so the Keystore works here');
    });

    test('a device without a Keystore may move on', () async {
      VaultKeyWrap.debugSupported = false;
      await fill();
      await write();
      expect(stored()['sealed'], isNull);
      expect(await readable(), isTrue);
    });

    test('before the start handed over the database there is no copy', () async {
      expect(await PlebzHandover.ready(), isFalse);
    });
  });
}
