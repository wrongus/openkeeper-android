package okandroid.save;

import com.jme3.util.SafeArrayList;

import java.io.DataInput;
import java.io.IOException;
import java.io.InvalidObjectException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Turns a freshly started game into the saved one. What both have, by the way that leads there, gets filled with the
 * saved values and stays the same object. So whoever knows it, like a listener, goes on to work. The rest is made new.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public final class GraphReader {

    /** What a class looked like when it was saved */
    private record Shape(String name, String lambda, String[] owners, String[] names, String[] types) {
    }

    private static final class Node {

        private Kind kind;
        private String type;
        private Shape shape;
        /** A value, or the values of the fields: primitives, and numbers of other nodes */
        private Object value;
        private int[] refs;
        private int comparator;

        private Object made;
        private Object backing;
        private boolean filled;
    }

    private final Map<Node, Object[]> lists = new IdentityHashMap<>();
    private final Externals externals;
    private final Set<String> kept;
    private final Map<String, Shape> shapes = new HashMap<>();
    private final Map<Shape, Field[]> fields = new IdentityHashMap<>();
    private final List<String> strings = new ArrayList<>();
    private final Map<Object, Boolean> used = new IdentityHashMap<>();
    private final ArrayDeque<Node> queue = new ArrayDeque<>();
    private final ArrayDeque<Node> pairs = new ArrayDeque<>();
    private final List<Node> hashed = new ArrayList<>();
    private Node[] nodes;
    private DataInput in;
    private int reused;

    /**
     * @param kept arrays that stay as the new game has them, as class#field, while what is in them gets filled. A newer
     * build may have more in there
     */
    public GraphReader(Externals externals, Set<String> kept) {
        this.externals = externals;
        this.kept = kept;
    }

    public int size() {
        return nodes.length;
    }

    public int reused() {
        return reused;
    }

    /** Reads the save. It doesn't touch the game yet */
    public void read(DataInput in) throws IOException {
        this.in = in;
        int version = in.readInt();
        if (version != GraphWriter.VERSION) {
            throw new InvalidObjectException("The save has format " + version);
        }
        int count = in.readInt();
        if (count < 2 || count > 20_000_000) {
            throw new InvalidObjectException("The save is damaged");
        }
        nodes = new Node[count];
        nodes[0] = new Node();
        nodes[0].kind = Kind.NULL;
        nodes[0].filled = true;
        for (int i = 1; i < count; i++) {
            nodes[i] = node();
        }
    }

    /** Fills the fresh game with what was read. If this fails, the game can't be used any more */
    public void restore(Object fresh) throws IOException, ReflectiveOperationException {
        pair(1, fresh);
        while (!pairs.isEmpty()) {
            pairChildren(pairs.poll());
        }
        if (nodes[1].made != fresh) {
            throw new InvalidObjectException("The save is of something else");
        }
        queue.add(nodes[1]);
        while (!queue.isEmpty()) {
            fill(queue.poll());
        }
        // These need to know the hash or the order of what is in them, so that has to be complete
        for (Node node : hashed) {
            fillHashed(node);
        }
        addNewListeners();
    }

    // Reading

    private int number() throws IOException {
        int n = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int b = in.readByte();
            n |= (b & 0x7F) << shift;
            if (b >= 0) {
                return n;
            }
        }
        throw new InvalidObjectException("The save is damaged");
    }

    private int length() throws IOException {
        int n = number();
        if (n < 0 || n > 50_000_000) {
            throw new InvalidObjectException("The save is damaged");
        }
        return n;
    }

    private int ref() throws IOException {
        int n = number();
        if (n < 0 || n >= nodes.length) {
            throw new InvalidObjectException("The save is damaged");
        }
        return n;
    }

    private int[] refs(int count) throws IOException {
        int[] refs = new int[count];
        for (int i = 0; i < count; i++) {
            refs[i] = ref();
        }
        return refs;
    }

    private String text() throws IOException {
        byte[] bytes = new byte[length()];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private String name() throws IOException {
        int id = number();
        if (id == 0) {
            strings.add(text());
            return strings.get(strings.size() - 1);
        }
        if (id < 0 || id > strings.size()) {
            throw new InvalidObjectException("The save is damaged");
        }
        return strings.get(id - 1);
    }

    private Node node() throws IOException {
        Node node = new Node();
        int kind = in.readByte();
        if (kind <= 0 || kind >= Kind.values().length) {
            throw new InvalidObjectException("The save is damaged");
        }
        node.kind = Kind.values()[kind];
        switch (node.kind) {
            case EXTERNAL, STRING -> node.value = text();
            case BOOLEAN, ATOMIC_BOOLEAN -> node.value = in.readBoolean();
            case BYTE -> node.value = in.readByte();
            case SHORT -> node.value = in.readShort();
            case CHARACTER -> node.value = in.readChar();
            case INTEGER, ATOMIC_INTEGER -> node.value = in.readInt();
            case LONG, ATOMIC_LONG -> node.value = in.readLong();
            case FLOAT -> node.value = in.readFloat();
            case DOUBLE -> node.value = in.readDouble();
            case ENUM, FIELD -> {
                node.type = name();
                node.value = name();
            }
            case CLASS -> node.type = name();
            case INSTANT -> node.value = Instant.now().minusSeconds(in.readLong()).minusNanos(in.readInt());
            case ARRAY -> {
                node.type = name();
                int length = length();
                if (isPrimitive(node.type)) {
                    Object[] values = new Object[length];
                    for (int i = 0; i < length; i++) {
                        values[i] = primitive(node.type);
                    }
                    node.value = values;
                } else {
                    node.refs = refs(length);
                }
            }
            case PLAIN, LAMBDA -> plain(node);
            case COLLECTION, SORTED_SET, FIXED_LIST, FIXED_SET, ENUM_SET -> {
                if (node.kind == Kind.COLLECTION || node.kind == Kind.ENUM_SET) {
                    node.type = name();
                } else if (node.kind == Kind.SORTED_SET) {
                    node.comparator = ref();
                }
                node.refs = refs(length());
            }
            case MAP, SORTED_MAP, FIXED_MAP, ENUM_MAP -> {
                if (node.kind == Kind.MAP) {
                    node.type = name();
                } else if (node.kind == Kind.SORTED_MAP) {
                    node.comparator = ref();
                }
                node.refs = refs(2 * length());
            }
            case WEAK_REFERENCE -> node.refs = refs(1);
            case BIT_SET -> {
                long[] bits = new long[length()];
                for (int i = 0; i < bits.length; i++) {
                    bits[i] = in.readLong();
                }
                node.value = bits;
            }
            default -> {
            }
        }
        return node;
    }

    private void plain(Node node) throws IOException {
        node.type = name();
        Shape shape = shapes.get(node.type);
        if (shape == null) {
            String lambda = name();
            int count = length();
            shape = new Shape(node.type, lambda, new String[count], new String[count], new String[count]);
            for (int i = 0; i < count; i++) {
                shape.owners[i] = name();
                shape.names[i] = name();
                shape.types[i] = name();
            }
            shapes.put(node.type, shape);
        }
        node.shape = shape;
        int count = shape.names.length;
        Object[] values = new Object[count];
        node.refs = new int[count];
        for (int i = 0; i < count; i++) {
            if (isPrimitive(shape.types[i])) {
                values[i] = primitive(shape.types[i]);
            } else {
                node.refs[i] = ref();
            }
        }
        node.value = values;
    }

    private static boolean isPrimitive(String type) {
        return switch (type) {
            case "boolean", "byte", "short", "char", "int", "long", "float", "double" -> true;
            default -> false;
        };
    }

    private Object primitive(String type) throws IOException {
        return switch (type) {
            case "boolean" -> in.readBoolean();
            case "byte" -> in.readByte();
            case "short" -> in.readShort();
            case "char" -> in.readChar();
            case "int" -> in.readInt();
            case "long" -> in.readLong();
            case "float" -> in.readFloat();
            default -> in.readDouble();
        };
    }

    // Finding what the new game has already

    private void pair(int id, Object fresh) {
        Node node = nodes[id];
        if (fresh == null || node.made != null || Kind.isValue(node.kind) || node.kind == Kind.EXTERNAL || node.kind == Kind.NULL
                || externals.nameOf(fresh) != null || used.containsKey(fresh) || Kind.of(fresh) != node.kind) {
            return;
        }
        boolean same = switch (node.kind) {
            case PLAIN, COLLECTION, MAP -> fresh.getClass().getName().equals(node.type) && !fresh.getClass().isRecord();
            case LAMBDA -> Objects.shape(fresh.getClass()).equals(node.shape.lambda);
            case ARRAY -> fresh.getClass().getComponentType().getName().equals(node.type)
                    && Array.getLength(fresh) == (node.refs != null ? node.refs.length : ((Object[]) node.value).length);
            // The others can't be changed or are not worth it
            case SORTED_SET, SORTED_MAP, ENUM_MAP, KEEP, ATOMIC_BOOLEAN, ATOMIC_INTEGER, ATOMIC_LONG, LOCK, RANDOM -> true;
            default -> false;
        };
        if (same) {
            node.made = fresh;
            used.put(fresh, true);
            reused++;
            pairs.add(node);
        }
    }

    private void pairChildren(Node node) throws ReflectiveOperationException {
        switch (node.kind) {
            case PLAIN, LAMBDA -> {
                Field[] now = fields(node.shape, node.made.getClass());
                if (node.made instanceof SafeArrayList<?> list) {
                    pairListeners(node, now, list);
                    return;
                }
                for (int i = 0; i < now.length; i++) {
                    if (now[i] != null && !now[i].getType().isPrimitive()) {
                        if (kept.contains(now[i].getDeclaringClass().getName() + "#" + now[i].getName())) {
                            keep(nodes[node.refs[i]], now[i].get(node.made));
                        } else {
                            pair(node.refs[i], now[i].get(node.made));
                        }
                    }
                }
            }
            case ARRAY -> {
                if (node.made instanceof Object[] array) {
                    pairList(node.refs, array);
                }
            }
            case COLLECTION -> {
                if (node.made instanceof List<?> list) {
                    pairList(node.refs, list.toArray());
                }
            }
            case MAP, SORTED_MAP, ENUM_MAP -> {
                Map<?, ?> map = (Map<?, ?>) node.made;
                for (int i = 0; i < node.refs.length; i += 2) {
                    Node key = nodes[node.refs[i]];
                    if (Kind.isValue(key.kind) || key.kind == Kind.EXTERNAL) {
                        try {
                            pair(node.refs[i + 1], map.get(get(key)));
                        } catch (ClassNotFoundException | ClassCastException | NullPointerException e) {
                            continue; // Then there is nothing like it
                        }
                    }
                }
            }
            default -> {
            }
        }
    }

    /** Those of the same class are the same, in their order */
    private void pairList(int[] refs, Object[] fresh) {
        for (int i = 0; i < refs.length; i++) {
            if (refs.length == fresh.length) {
                pair(refs[i], fresh[i]);
            }
            for (int j = 0; j < fresh.length && nodes[refs[i]].made == null && (nodes[refs[i]].kind == Kind.PLAIN || nodes[refs[i]].kind == Kind.LAMBDA); j++) {
                pair(refs[i], fresh[j]);
            }
        }
    }

    /** It holds them in either of two ways, which depends on what was last done with it */
    private void pairListeners(Node node, Field[] now, SafeArrayList<?> list) {
        for (int i = 0; i < now.length; i++) {
            Node held = nodes[node.refs[i]];
            if (now[i] != null && (held.kind == Kind.ARRAY || held.kind == Kind.COLLECTION)) {
                Object[] fresh = list.toArray();
                pairList(held.refs, fresh);
                lists.put(node, fresh);
            }
        }
    }

    /** Listeners that the game only has since after the save */
    private void addNewListeners() {
        Set<String> saved = new HashSet<>();
        for (Node node : nodes) {
            if (node.shape != null) {
                saved.add(node.kind == Kind.LAMBDA ? node.shape.lambda : node.type);
            }
        }
        lists.forEach((node, fresh) -> {
            for (Object listener : fresh) {
                Kind kind = Kind.of(listener);
                if (kind == Kind.LAMBDA && !saved.contains(Objects.shape(listener.getClass()))
                        || kind == Kind.PLAIN && !saved.contains(listener.getClass().getName())) {
                    ((SafeArrayList) node.made).add(listener);
                }
            }
        });
    }

    private void keep(Node node, Object array) {
        if (node.kind == Kind.ARRAY && node.made == null && array instanceof Object[] fresh) {
            pairList(node.refs, fresh);
            node.made = array;
            node.filled = true;
            used.put(array, true);
            for (int ref : node.refs) {
                if (nodes[ref].made != null) {
                    queue.add(nodes[ref]);
                }
            }
        }
    }

    // Making the rest

    private Field[] fields(Shape shape, Class<?> type) {
        return fields.computeIfAbsent(shape, s -> {
            Field[] now = Objects.fields(type);
            Field[] found = new Field[s.names.length];
            for (int i = 0; i < found.length; i++) {
                if (!s.lambda.isEmpty()) {
                    found[i] = now[i]; // The shape says that they are the same, only the names may differ
                    continue;
                }
                for (Field field : now) {
                    if (field.getName().equals(s.names[i]) && field.getDeclaringClass().getName().equals(s.owners[i])
                            && field.getType().getName().equals(s.types[i])) {
                        found[i] = field;
                    }
                }
            }
            return found;
        });
    }

    private Object get(int id) throws ReflectiveOperationException, IOException {
        return id == 0 ? null : get(nodes[id]);
    }

    private Object get(Node node) throws ReflectiveOperationException {
        if (node.made == null) {
            node.made = make(node);
        }
        if (!node.filled) {
            queue.add(node);
        }
        return node.made;
    }

    private Object make(Node node) throws ReflectiveOperationException {
        return switch (node.kind) {
            case EXTERNAL -> externals.find((String) node.value);
            case STRING, BOOLEAN, BYTE, SHORT, CHARACTER, INTEGER, LONG, FLOAT, DOUBLE, INSTANT -> node.value;
            case ENUM -> constant(node.type, (String) node.value);
            case CLASS -> Objects.type(node.type);
            case FIELD -> {
                Field field = Objects.type(node.type).getDeclaredField((String) node.value);
                field.setAccessible(true);
                yield field;
            }
            case ARRAY -> Array.newInstance(Objects.type(node.type),
                    node.refs != null ? node.refs.length : ((Object[]) node.value).length);
            case PLAIN -> plain(node, Objects.type(node.type));
            case LAMBDA -> lambda(node);
            case COLLECTION -> Kind.COLLECTIONS.get(node.type).get();
            case MAP -> Kind.MAPS.get(node.type).get();
            case SORTED_SET -> new TreeSet((Comparator) comparator(node));
            case SORTED_MAP -> new TreeMap((Comparator) comparator(node));
            case ENUM_SET -> node.type.isEmpty() ? new HashSet<>() : EnumSet.noneOf((Class) Objects.type(node.type));
            case ENUM_MAP -> node.refs.length == 0 ? new HashMap<>() : new EnumMap((Class) Objects.type(nodes[node.refs[0]].type));
            case FIXED_LIST -> Collections.unmodifiableList((List) (node.backing = new ArrayList<>()));
            case FIXED_SET -> Collections.unmodifiableSet((Set) (node.backing = new LinkedHashSet<>()));
            case FIXED_MAP -> Collections.unmodifiableMap((Map) (node.backing = new LinkedHashMap<>()));
            case ATOMIC_BOOLEAN -> new AtomicBoolean();
            case ATOMIC_INTEGER -> new AtomicInteger();
            case ATOMIC_LONG -> new AtomicLong();
            case RANDOM -> new Random();
            case LOCK -> new Object();
            case BIT_SET -> BitSet.valueOf((long[]) node.value);
            case WEAK_REFERENCE -> new WeakReference<>(node.refs[0] == 0 ? null : get(nodes[node.refs[0]]));
            default -> throw new ClassNotFoundException("The new game has no counterpart of a saved " + node.kind);
        };
    }

    /** Null if it has no counterpart, which is only fine for the settings of a level. The new game has read those itself */
    private static Object constant(String type, String name) throws ClassNotFoundException {
        Object[] constants = Objects.type(type).getEnumConstants();
        for (String known : new String[]{name, Renamed.constant(type, name)}) {
            for (Object constant : constants) {
                if (((Enum<?>) constant).name().equals(known)) {
                    return constant;
                }
            }
        }
        if (type.startsWith(Renamed.LEVEL)) {
            return null;
        }
        throw new ClassNotFoundException("The new game has no " + type + "#" + name);
    }

    private boolean isGone(int ref) throws ReflectiveOperationException, IOException {
        return nodes[ref].kind == Kind.ENUM && get(ref) == null;
    }

    private Object plain(Node node, Class<?> type) throws ReflectiveOperationException {
        if (!type.isRecord()) {
            return Objects.allocate(type);
        }
        // Can't be changed afterwards
        RecordComponent[] components = type.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] arguments = new Object[components.length];
        Object[] values = (Object[]) node.value;
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            boolean found = false;
            for (int j = 0; j < values.length; j++) {
                if (node.shape.names[j].equals(components[i].getName()) && node.shape.types[j].equals(types[i].getName())) {
                    arguments[i] = types[i].isPrimitive() ? values[j] : node.refs[j] == 0 ? null : get(nodes[node.refs[j]]);
                    found = true;
                }
            }
            // A number or a yes or no that is new starts out as 0 or no
            if (!found && types[i].isPrimitive()) {
                arguments[i] = Array.get(Array.newInstance(types[i], 1), 0);
            } else if (!found) {
                throw new ClassNotFoundException("Another build has a different " + node.type);
            }
        }
        Constructor<?> constructor = type.getDeclaredConstructor(types);
        constructor.setAccessible(true);
        node.filled = true;
        return constructor.newInstance(arguments);
    }

    private Object comparator(Node node) throws ReflectiveOperationException {
        return node.comparator == 0 ? null : get(nodes[node.comparator]);
    }

    private Object lambda(Node node) throws ReflectiveOperationException {
        Class<?> type = Objects.type(node.type);
        if (!Objects.shape(type).equals(node.shape.lambda)) {
            throw new ClassNotFoundException("Another build has different code in " + node.type);
        }
        return Objects.allocate(type);
    }

    private void fill(Node node) throws ReflectiveOperationException, IOException {
        if (node.filled) {
            return;
        }
        node.filled = true;
        switch (node.kind) {
            case ARRAY -> {
                for (int i = 0; i < Array.getLength(node.made); i++) {
                    Array.set(node.made, i, node.refs != null ? get(node.refs[i]) : ((Object[]) node.value)[i]);
                }
            }
            case PLAIN, LAMBDA -> {
                Field[] now = fields(node.shape, node.made.getClass());
                Object[] values = (Object[]) node.value;
                for (int i = 0; i < now.length; i++) {
                    if (now[i] != null) {
                        Objects.set(now[i], node.made, now[i].getType().isPrimitive() ? values[i] : get(node.refs[i]));
                    }
                }
            }
            case COLLECTION, FIXED_LIST -> {
                Collection all = (Collection) (node.backing != null ? node.backing : node.made);
                if (all instanceof Set) {
                    later(node);
                } else {
                    all.clear();
                    List<Object> elements = new ArrayList<>(node.refs.length);
                    for (int ref : node.refs) {
                        elements.add(get(ref));
                    }
                    all.addAll(elements);
                }
            }
            case SORTED_SET, FIXED_SET, ENUM_SET, MAP, SORTED_MAP, FIXED_MAP, ENUM_MAP -> later(node);
            case ATOMIC_BOOLEAN -> ((AtomicBoolean) node.made).set((Boolean) node.value);
            case ATOMIC_INTEGER -> ((AtomicInteger) node.made).set((Integer) node.value);
            case ATOMIC_LONG -> ((AtomicLong) node.made).set((Long) node.value);
            default -> {
            }
        }
    }

    private void later(Node node) throws ReflectiveOperationException, IOException {
        hashed.add(node);
        for (int ref : node.refs) {
            get(ref);
        }
    }

    private void fillHashed(Node node) throws ReflectiveOperationException, IOException {
        Object target = node.backing != null ? node.backing : node.made;
        if (target instanceof Map map) {
            map.clear();
            for (int i = 0; i < node.refs.length; i += 2) {
                if (!isGone(node.refs[i])) {
                    map.put(get(node.refs[i]), get(node.refs[i + 1]));
                }
            }
        } else {
            Collection all = (Collection) target;
            all.clear();
            for (int ref : node.refs) {
                if (!isGone(ref)) {
                    all.add(get(ref));
                }
            }
        }
    }

    /** What this build has more of in it than the save knows, and which the new game had none of to complete it */
    public List<Object> incomplete() {
        List<Object> all = new ArrayList<>();
        for (Node node : nodes) {
            if (node.kind == Kind.PLAIN && node.made != null && !used.containsKey(node.made) && !node.made.getClass().isRecord()) {
                Set<Field> known = new HashSet<>(Arrays.asList(fields(node.shape, node.made.getClass())));
                if (!known.containsAll(Arrays.asList(Objects.fields(node.made.getClass())))) {
                    all.add(node.made);
                }
            }
        }
        return all;
    }

}
