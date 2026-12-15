/// A map that holds at most [maxEntries] entries and, when a new key would
/// exceed that, drops the one used longest ago. Reading a key counts as use.
///
/// For session caches in a process that stays alive for days on a TV box:
/// an unbounded map there grows with every title, channel or page the viewer
/// passes, and the app gets slower the longer it runs.
class LruMap<K, V> {
  LruMap(this.maxEntries) : assert(maxEntries > 0);

  final int maxEntries;

  // A plain map literal is a LinkedHashMap: iteration follows insertion order,
  // so the first key is the one used longest ago.
  final Map<K, V> _entries = {};

  int get length => _entries.length;
  bool get isEmpty => _entries.isEmpty;
  Iterable<K> get keys => _entries.keys;
  Iterable<V> get values => _entries.values;

  bool containsKey(Object? key) => _entries.containsKey(key);

  /// The value for [key], or null; marks [key] as just used.
  V? operator [](Object? key) {
    if (!_entries.containsKey(key)) return null;
    final value = _entries.remove(key) as V;
    _entries[key as K] = value;
    return value;
  }

  void operator []=(K key, V value) {
    _entries.remove(key);
    _entries[key] = value;
    _trim();
  }

  V putIfAbsent(K key, V Function() ifAbsent) {
    if (_entries.containsKey(key)) return this[key] as V;
    final value = ifAbsent();
    this[key] = value;
    return value;
  }

  V? remove(Object? key) => _entries.remove(key);

  void removeWhere(bool Function(K key, V value) test) => _entries.removeWhere(test);

  void clear() => _entries.clear();

  void _trim() {
    while (_entries.length > maxEntries) {
      _entries.remove(_entries.keys.first);
    }
  }
}
