package okandroid.save;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The things around a dungeon that a save refers to by name: the level's data, which gets read from the game's files
 * again, constants of the code, and whatever the caller adds.
 */
public final class Externals {

    private final Map<Object, String> names = new IdentityHashMap<>();
    private final Map<String, Object> objects = new HashMap<>();
    private final Set<Class<?>> known = new HashSet<>();

    public void add(String name, Object object) {
        if (object != null && names.putIfAbsent(object, name) == null) {
            objects.put(name, object);
        }
    }

    /** Adds everything that this one leads to, named by the way there. */
    public void addAll(String name, Object root) throws ReflectiveOperationException {
        ArrayDeque<Object> queue = new ArrayDeque<>();
        visit(name, root, queue);
        while (!queue.isEmpty()) {
            Object object = queue.poll();
            String path = names.get(object);
            if (object instanceof Object[] array) {
                for (int i = 0; i < array.length; i++) {
                    visit(path + "/" + i, array[i], queue);
                }
            } else if (object instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    Object key = entry.getKey();
                    visit(path + "/" + (key instanceof Class<?> c ? c.getName() : key), entry.getValue(), queue);
                }
            } else if (object instanceof Collection<?> all) {
                int i = 0;
                for (Object element : all) {
                    visit(path + "/" + i++, element, queue);
                }
            } else if (!Objects.isJava(object.getClass())) {
                for (Field field : Objects.fields(object.getClass())) {
                    if (!field.getType().isPrimitive()) {
                        visit(path + "/" + field.getName(), field.get(object), queue);
                    }
                }
            }
        }
    }

    private void visit(String path, Object object, ArrayDeque<Object> queue) {
        if (object == null || names.containsKey(object)) {
            return;
        }
        Kind kind = Kind.of(object);
        if (kind != null && Kind.isValue(kind)) {
            return;
        }
        add(path, object);
        queue.add(object);
    }

    /** Constants, like an empty array that everybody shares */
    void learn(Class<?> type) throws ReflectiveOperationException {
        if (type.isArray() || Objects.isJava(type) || Objects.isLambda(type) || !known.add(type)) {
            return;
        }
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && Modifier.isFinal(field.getModifiers()) && !field.getType().isPrimitive()) {
                field.setAccessible(true);
                Object value = field.get(null);
                Kind kind = Kind.of(value);
                if (value != null && (kind == null || !Kind.isValue(kind))) {
                    add("static:" + type.getName() + "#" + field.getName(), value);
                }
            }
        }
        if (type.getSuperclass() != null) {
            learn(type.getSuperclass());
        }
    }

    String nameOf(Object object) {
        return names.get(object);
    }

    Object find(String name) throws ReflectiveOperationException {
        Object found = objects.get(name);
        if (found == null && name.startsWith("static:")) {
            int split = name.indexOf('#');
            Field field = Objects.type(name.substring(7, split)).getDeclaredField(name.substring(split + 1));
            field.setAccessible(true);
            found = field.get(null);
        }
        if (found == null) {
            found = objects.get(Renamed.path(name));
        }
        if (found == null && name.startsWith("level/variables/")) {
            return null; // A setting that isn't one any more, see GraphReader
        }
        if (found == null) {
            throw new ClassNotFoundException("The save needs " + name + ", which is not in this level");
        }
        return found;
    }

    List<String> all() {
        return List.copyOf(names.values());
    }
}
