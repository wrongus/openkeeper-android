package okandroid.save;

import java.io.DataOutput;
import java.io.IOException;
import java.io.NotSerializableException;
import java.lang.ref.Reference;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Writes an object and everything that belongs to it. Nothing may change them meanwhile. */
public final class GraphWriter {

    static final int VERSION = 1;

    private final Externals externals;
    /** Lists that only know what others use, as class#field. What nobody else has is left out */
    private final Set<String> loose;
    private final Map<Object, Integer> ids = new IdentityHashMap<>();
    private final List<Object> objects = new ArrayList<>();
    private final List<String> paths = new ArrayList<>();
    private final Map<Object, Integer> values = new HashMap<>();
    private final Set<Object> looseLists = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<String, Integer> strings = new HashMap<>();
    private final Set<Class<?>> described = new HashSet<>();
    private DataOutput out;

    public GraphWriter(Externals externals, Set<String> loose) {
        this.externals = externals;
        this.loose = loose;
        objects.add(null);
        paths.add("");
    }

    public int size() {
        return objects.size();
    }

    public void write(Object root, DataOutput out) throws IOException, ReflectiveOperationException {
        this.out = out;
        id(root, "");
        for (int i = 1; i < objects.size(); i++) {
            discover(objects.get(i), paths.get(i));
        }
        out.writeInt(VERSION);
        out.writeInt(objects.size());
        for (int i = 1; i < objects.size(); i++) {
            write(i);
        }
    }

    private int id(Object object, String path) throws ReflectiveOperationException, IOException {
        if (object == null) {
            return 0;
        }
        Kind kind = Kind.of(object);
        boolean value = kind != null && Kind.isValue(kind);
        Integer id = value ? values.get(object) : ids.get(object);
        if (id != null) {
            return id;
        }
        if (!value) {
            externals.learn(object.getClass());
        }
        if (kind == null && externals.nameOf(object) == null) {
            throw new NotSerializableException(object.getClass().getName() + " at " + path);
        }
        id = objects.size();
        objects.add(object);
        paths.add(path);
        if (value) {
            values.put(object, id);
        } else {
            ids.put(object, id);
        }
        return id;
    }

    private void discover(Object object, String path) throws ReflectiveOperationException, IOException {
        if (externals.nameOf(object) != null || looseLists.contains(object)) {
            return;
        }
        Kind kind = Kind.of(object);
        switch (kind) {
            case ARRAY -> {
                if (object instanceof Object[] array) {
                    for (Object element : array) {
                        id(element, path + "[]");
                    }
                }
            }
            case PLAIN, LAMBDA -> {
                String name = object.getClass().getName();
                for (Field field : Objects.fields(object.getClass())) {
                    if (!field.getType().isPrimitive()) {
                        Object value = field.get(object);
                        if (value != null && loose.contains(field.getDeclaringClass().getName() + "#" + field.getName())) {
                            looseLists.add(value);
                        }
                        id(value, name.substring(name.lastIndexOf('.') + 1) + "." + field.getName());
                    }
                }
            }
            case COLLECTION, SORTED_SET, FIXED_LIST, FIXED_SET, ENUM_SET -> {
                if (object instanceof TreeSet<?> tree) {
                    id(tree.comparator(), path + "<>");
                }
                for (Object element : (Collection<?>) object) {
                    id(element, path + "()");
                }
            }
            case MAP, SORTED_MAP, FIXED_MAP, ENUM_MAP -> {
                if (object instanceof TreeMap<?, ?> tree) {
                    id(tree.comparator(), path + "<>");
                }
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) object).entrySet()) {
                    id(entry.getKey(), path + "{key}");
                    id(entry.getValue(), path + "{}");
                }
            }
            case WEAK_REFERENCE -> id(((Reference<?>) object).get(), path + "~");
            default -> {
            }
        }
    }

    private int known(Object object) throws ReflectiveOperationException, IOException {
        if (object == null) {
            return 0;
        }
        Kind kind = Kind.of(object);
        Integer id = kind != null && Kind.isValue(kind) ? values.get(object) : ids.get(object);
        if (id == null) {
            throw new IllegalStateException("Changed while saving: " + object.getClass());
        }
        return id;
    }

    /** Small numbers take less space this way */
    private void number(int n) throws IOException {
        while ((n & ~0x7F) != 0) {
            out.writeByte(n & 0x7F | 0x80);
            n >>>= 7;
        }
        out.writeByte(n);
    }

    private void name(String s) throws IOException {
        Integer id = strings.get(s);
        if (id == null) {
            strings.put(s, strings.size() + 1);
            number(0);
            text(s);
        } else {
            number(id);
        }
    }

    private void text(String s) throws IOException {
        byte[] bytes = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        number(bytes.length);
        out.write(bytes);
    }

    private void write(int index) throws IOException, ReflectiveOperationException {
        Object object = objects.get(index);
        String external = externals.nameOf(object);
        Kind kind = external != null ? Kind.EXTERNAL : Kind.of(object);
        out.writeByte(kind.ordinal());
        switch (kind) {
            case EXTERNAL -> text(external);
            case STRING -> text((String) object);
            case BOOLEAN -> out.writeBoolean((Boolean) object);
            case BYTE -> out.writeByte((Byte) object);
            case SHORT -> out.writeShort((Short) object);
            case CHARACTER -> out.writeChar((Character) object);
            case INTEGER -> out.writeInt((Integer) object);
            case LONG -> out.writeLong((Long) object);
            case FLOAT -> out.writeFloat((Float) object);
            case DOUBLE -> out.writeDouble((Double) object);
            case ENUM -> {
                name(((Enum<?>) object).getDeclaringClass().getName());
                name(((Enum<?>) object).name());
            }
            case CLASS -> name(((Class<?>) object).getName());
            case FIELD -> {
                name(((Field) object).getDeclaringClass().getName());
                name(((Field) object).getName());
            }
            case INSTANT -> {
                // How long ago, as the clock goes on while nobody plays
                java.time.Duration ago = java.time.Duration.between((Instant) object, Instant.now());
                out.writeLong(ago.getSeconds());
                out.writeInt(ago.getNano());
            }
            case ARRAY -> array(object);
            case PLAIN, LAMBDA -> plain(object, kind);
            case COLLECTION, SORTED_SET, FIXED_LIST, FIXED_SET -> {
                if (kind == Kind.COLLECTION) {
                    name(object.getClass().getName());
                } else if (kind == Kind.SORTED_SET) {
                    number(known(((TreeSet<?>) object).comparator()));
                }
                Collection<?> all = (Collection<?>) object;
                if (looseLists.contains(object)) {
                    all = all.stream().filter(ids::containsKey).toList();
                }
                number(all.size());
                for (Object element : all) {
                    number(known(element));
                }
            }
            case ENUM_SET -> {
                EnumSet<?> set = (EnumSet<?>) object;
                EnumSet<?> sample = set.isEmpty() ? EnumSet.complementOf(set) : set;
                name(sample.isEmpty() ? "" : sample.iterator().next().getDeclaringClass().getName());
                number(set.size());
                for (Object element : set) {
                    number(known(element));
                }
            }
            case MAP, SORTED_MAP, FIXED_MAP, ENUM_MAP -> {
                if (kind == Kind.MAP) {
                    name(object.getClass().getName());
                } else if (kind == Kind.SORTED_MAP) {
                    number(known(((TreeMap<?, ?>) object).comparator()));
                }
                Map<?, ?> map = (Map<?, ?>) object;
                number(map.size());
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    number(known(entry.getKey()));
                    number(known(entry.getValue()));
                }
            }
            case WEAK_REFERENCE -> {
                Object target = ((Reference<?>) object).get();
                number(target == null || !ids.containsKey(target) ? 0 : known(target));
            }
            case ATOMIC_BOOLEAN -> out.writeBoolean(((AtomicBoolean) object).get());
            case ATOMIC_INTEGER -> out.writeInt(((AtomicInteger) object).get());
            case ATOMIC_LONG -> out.writeLong(((AtomicLong) object).get());
            case BIT_SET -> {
                long[] bits = ((BitSet) object).toLongArray();
                number(bits.length);
                for (long l : bits) {
                    out.writeLong(l);
                }
            }
            default -> {
            }
        }
    }

    private void array(Object object) throws IOException, ReflectiveOperationException {
        Class<?> type = object.getClass().getComponentType();
        int length = Array.getLength(object);
        name(type.getName());
        number(length);
        for (int i = 0; i < length; i++) {
            if (type.isPrimitive()) {
                primitive(type, Array.get(object, i));
            } else {
                number(known(Array.get(object, i)));
            }
        }
    }

    private void plain(Object object, Kind kind) throws IOException, ReflectiveOperationException {
        Class<?> type = object.getClass();
        Field[] fields = Objects.fields(type);
        name(type.getName());
        // What the class looked like, so that a later build can tell what is what
        if (described.add(type)) {
            name(kind == Kind.LAMBDA ? Objects.shape(type) : "");
            number(fields.length);
            for (Field field : fields) {
                name(field.getDeclaringClass().getName());
                name(field.getName());
                name(field.getType().getName());
            }
        }
        for (Field field : fields) {
            if (field.getType().isPrimitive()) {
                primitive(field.getType(), field.get(object));
            } else {
                number(known(field.get(object)));
            }
        }
    }

    private void primitive(Class<?> type, Object value) throws IOException {
        switch (type.getName()) {
            case "boolean" -> out.writeBoolean((Boolean) value);
            case "byte" -> out.writeByte((Byte) value);
            case "short" -> out.writeShort((Short) value);
            case "char" -> out.writeChar((Character) value);
            case "int" -> out.writeInt((Integer) value);
            case "long" -> out.writeLong((Long) value);
            case "float" -> out.writeFloat((Float) value);
            default -> out.writeDouble((Double) value);
        }
    }
}
