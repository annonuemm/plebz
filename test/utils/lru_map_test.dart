import 'package:flutter_test/flutter_test.dart';
import 'package:plezy/utils/lru_map.dart';

void main() {
  test('drops the entry used longest ago once full', () {
    final map = LruMap<String, int>(3)
      ..['a'] = 1
      ..['b'] = 2
      ..['c'] = 3;
    expect(map['a'], 1); // a is now the most recent
    map['d'] = 4;
    expect(map.containsKey('b'), isFalse);
    expect(map.keys, ['c', 'a', 'd']);
    expect(map.length, 3);
  });

  test('writing an existing key refreshes it without growing', () {
    final map = LruMap<String, int>(2)
      ..['a'] = 1
      ..['b'] = 2
      ..['a'] = 10
      ..['c'] = 3;
    expect(map.keys, ['a', 'c']);
    expect(map['a'], 10);
  });

  test('putIfAbsent keeps an existing value and stores a new one', () {
    final map = LruMap<String, int>(2);
    expect(map.putIfAbsent('a', () => 1), 1);
    expect(map.putIfAbsent('a', () => 2), 1);
    map.putIfAbsent('b', () => 2);
    map.putIfAbsent('c', () => 3);
    expect(map.keys, ['b', 'c']);
  });

  test('a stored null is a value, not a miss', () {
    final map = LruMap<String, int?>(2)..['a'] = null;
    expect(map.containsKey('a'), isTrue);
    expect(map['a'], isNull);
  });
}
