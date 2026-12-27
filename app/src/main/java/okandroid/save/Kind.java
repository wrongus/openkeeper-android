package okandroid.save;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/** How an object gets written down. Java's own classes don't let anyone look inside, so each needs its way. */
enum Kind {
    NULL, EXTERNAL, STRING, BOOLEAN, BYTE, SHORT, CHARACTER, INTEGER, LONG, FLOAT, DOUBLE, ENUM, CLASS, FIELD, INSTANT,
    ARRAY, PLAIN, LAMBDA, COLLECTION, SORTED_SET, MAP, SORTED_MAP, ENUM_SET, ENUM_MAP,
    /** Collections that can't be changed: they get wrapped around a normal one */
    FIXED_LIST, FIXED_SET, FIXED_MAP,
    /** The values or keys of a map somewhere else, or a lock: the new game has its own */
    KEEP,
    ATOMIC_BOOLEAN, ATOMIC_INTEGER, ATOMIC_LONG, RANDOM, WEAK_REFERENCE, BIT_SET, LOCK;

    static final Map<String, Supplier<Collection<?>>> COLLECTIONS = new HashMap<>();
    static final Map<String, Supplier<Map<?, ?>>> MAPS = new HashMap<>();

    static {
        COLLECTIONS.put("java.util.ArrayList", ArrayList::new);
        COLLECTIONS.put("java.util.LinkedList", LinkedList::new);
        COLLECTIONS.put("java.util.ArrayDeque", ArrayDeque::new);
        COLLECTIONS.put("java.util.HashSet", HashSet::new);
        COLLECTIONS.put("java.util.LinkedHashSet", LinkedHashSet::new);
        COLLECTIONS.put("java.util.concurrent.ConcurrentLinkedQueue", ConcurrentLinkedQueue::new);
        COLLECTIONS.put("java.util.concurrent.LinkedBlockingQueue", LinkedBlockingQueue::new);
        COLLECTIONS.put("java.util.concurrent.CopyOnWriteArrayList", CopyOnWriteArrayList::new);
        COLLECTIONS.put("java.util.concurrent.ConcurrentHashMap$KeySetView", ConcurrentHashMap::newKeySet);
        MAPS.put("java.util.HashMap", HashMap::new);
        MAPS.put("java.util.LinkedHashMap", LinkedHashMap::new);
        MAPS.put("java.util.WeakHashMap", WeakHashMap::new);
        MAPS.put("java.util.concurrent.ConcurrentHashMap", ConcurrentHashMap::new);
    }

    static Kind of(Object o) {
        if (o == null) {
            return NULL;
        }
        if (o instanceof Enum) {
            return ENUM;
        }
        Class<?> type = o.getClass();
        if (type.isArray()) {
            return ARRAY;
        }
        if (Objects.isLambda(type)) {
            return LAMBDA;
        }
        if (!Objects.isJava(type)) {
            return PLAIN;
        }
        String name = type.getName();
        switch (name) {
            case "java.lang.String":
                return STRING;
            case "java.lang.Boolean":
                return BOOLEAN;
            case "java.lang.Byte":
                return BYTE;
            case "java.lang.Short":
                return SHORT;
            case "java.lang.Character":
                return CHARACTER;
            case "java.lang.Integer":
                return INTEGER;
            case "java.lang.Long":
                return LONG;
            case "java.lang.Float":
                return FLOAT;
            case "java.lang.Double":
                return DOUBLE;
            case "java.lang.Class":
                return CLASS;
            case "java.lang.reflect.Field":
                return FIELD;
            case "java.time.Instant":
                return INSTANT;
            case "java.lang.Object":
                return LOCK;
            case "java.util.TreeSet":
                return SORTED_SET;
            case "java.util.TreeMap":
                return SORTED_MAP;
            case "java.lang.ref.WeakReference":
                return WEAK_REFERENCE;
            default:
        }
        if (o instanceof AtomicBoolean) {
            return ATOMIC_BOOLEAN;
        } else if (o instanceof AtomicInteger) {
            return ATOMIC_INTEGER;
        } else if (o instanceof AtomicLong) {
            return ATOMIC_LONG;
        } else if (o instanceof RandomGenerator) {
            return RANDOM;
        } else if (o instanceof BitSet) {
            return BIT_SET;
        } else if (o instanceof EnumSet) {
            return ENUM_SET;
        } else if (o instanceof EnumMap) {
            return ENUM_MAP;
        } else if (COLLECTIONS.containsKey(name)) {
            return COLLECTION;
        } else if (MAPS.containsKey(name)) {
            return MAP;
        } else if (name.startsWith("java.util.concurrent.locks.") || name.matches(".*Map\\$(Values|KeySet|EntrySet|ValuesView).*")) {
            return KEEP;
        } else if (o instanceof PriorityQueue) {
            return null;
        } else if (o instanceof List) {
            return FIXED_LIST;
        } else if (o instanceof Set) {
            return o instanceof SortedSet ? null : FIXED_SET;
        } else if (o instanceof Map) {
            return o instanceof SortedMap ? null : FIXED_MAP;
        } else if (o instanceof Collection) {
            return FIXED_LIST;
        }
        return null;
    }

    static boolean isValue(Kind kind) {
        return kind.compareTo(STRING) >= 0 && kind.compareTo(INSTANT) <= 0;
    }
}
