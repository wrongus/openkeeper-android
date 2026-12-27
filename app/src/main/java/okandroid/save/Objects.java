package okandroid.save;

import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Reflection that saving and loading share. */
final class Objects {

    private static final Map<Class<?>, Field[]> FIELDS = new ConcurrentHashMap<>();
    private static final Object UNSAFE;
    private static final Method ALLOCATE;
    private static final Method OFFSET;
    private static final Map<Class<?>, Method> PUT = new ConcurrentHashMap<>();

    static {
        try {
            Class<?> type = Class.forName("sun.misc.Unsafe");
            Field field = type.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            UNSAFE = field.get(null);
            ALLOCATE = type.getMethod("allocateInstance", Class.class);
            OFFSET = type.getMethod("objectFieldOffset", Field.class);
            for (Class<?> of : new Class<?>[]{boolean.class, byte.class, short.class, char.class, int.class, long.class, float.class,
                double.class, Object.class}) {
                String name = of.getSimpleName();
                PUT.put(of, type.getMethod("put" + Character.toUpperCase(name.charAt(0)) + name.substring(1), Object.class, long.class, of));
            }
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Objects() {
    }

    /** All the fields of an object, also the inherited ones. Not those of Java's own classes, which are out of reach. */
    static Field[] fields(Class<?> type) {
        return FIELDS.computeIfAbsent(type, t -> {
            List<Field> all = new ArrayList<>();
            for (Class<?> c = t; c != null && !isJava(c); c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers())) {
                        field.setAccessible(true);
                        all.add(field);
                    }
                }
            }
            return all.toArray(new Field[0]);
        });
    }

    static boolean isJava(Class<?> type) {
        String name = type.getName();
        return name.startsWith("java.") || name.startsWith("jdk.") || name.startsWith("sun.") || name.startsWith("libcore.");
    }

    /** Whether it is a piece of code, which the compiler gives a different name each time. */
    static boolean isLambda(Class<?> type) {
        return type.getName().contains("$$ExternalSynthetic") || type.getName().contains("$$Lambda");
    }

    /** What two builds of the same piece of code have in common */
    static String shape(Class<?> lambda) {
        StringBuilder shape = new StringBuilder(owner(lambda));
        for (Class<?> type : lambda.getInterfaces()) {
            shape.append('|').append(type.getName());
        }
        for (Field field : fields(lambda)) {
            shape.append('|').append(field.getType().getName());
        }
        return shape.toString();
    }

    private static String owner(Class<?> lambda) {
        String name = lambda.getName();
        return name.substring(0, name.indexOf("$$"));
    }

    /** Makes an object without running any of its code. */
    static Object allocate(Class<?> type) throws ReflectiveOperationException {
        return ALLOCATE.invoke(UNSAFE, type);
    }

    static void set(Field field, Object object, Object value) throws ReflectiveOperationException {
        if (Modifier.isFinal(field.getModifiers())) {
            // Records and lambdas do not allow it the normal way
            Class<?> type = field.getType();
            Object now = field.get(object);
            if (type.isPrimitive() ? now.equals(value) : now == value) {
                return;
            }
            PUT.get(type.isPrimitive() ? type : Object.class).invoke(UNSAFE, object, OFFSET.invoke(UNSAFE, field), value);
        } else {
            field.set(object, value);
        }
    }

    static Class<?> type(String name) throws ClassNotFoundException {
        if (name.length() < 8) {
            Class<?> primitive = switch (name) {
                case "boolean", "byte", "short", "char", "int", "long", "float", "double" ->
                    MethodType.fromMethodDescriptorString("()" + switch (name) {
                        case "boolean" -> "Z";
                        case "byte" -> "B";
                        case "short" -> "S";
                        case "char" -> "C";
                        case "int" -> "I";
                        case "long" -> "J";
                        case "float" -> "F";
                        default -> "D";
                    }, null).returnType();
                default -> null;
            };
            if (primitive != null) {
                return primitive;
            }
        }
        return Class.forName(name, false, Objects.class.getClassLoader());
    }
}
