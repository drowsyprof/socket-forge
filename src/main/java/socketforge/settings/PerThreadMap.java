package socketforge.settings;

import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * A map where a thread can have values of its own: it reads those, and every other thread reads the
 * shared ones. Changes to the map itself are to the shared values.
 */
final class PerThreadMap<K, V> extends AbstractMap<K, V> {
    private final Map<K, V> shared;
    private final ThreadLocal<Map<K, V>> own = ThreadLocal.withInitial(HashMap::new);

    PerThreadMap(Map<K, V> shared) { this.shared = shared; }

    /** Gives the calling thread its own value, until it gets another. */
    void putHere(K key, V value) { own.get().put(key, value); }

    @Override public V get(Object key) {
        V mine = own.get().get(key);
        return mine != null ? mine : shared.get(key);
    }
    @Override public boolean containsKey(Object key) { return own.get().containsKey(key) || shared.containsKey(key); }
    @Override public V put(K key, V value) { return shared.put(key, value); }
    @Override public V remove(Object key) { return shared.remove(key); }
    @Override public void clear() { shared.clear(); }
    @Override public Set<Entry<K, V>> entrySet() { return shared.entrySet(); }
}
