package okandroid.app;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;
import java.util.concurrent.ConcurrentHashMap;

/** The game's converted texts, UTF-8 properties files. */
public final class Bundles {

    private static final Map<String, ResourceBundle> CACHE = new ConcurrentHashMap<>();

    private Bundles() {
    }

    public static ResourceBundle get(Path folder, String baseName) {
        ResourceBundle cached = CACHE.get(baseName);
        if (cached != null) {
            return cached;
        }
        Path file = folder.resolve(baseName + ".properties");
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            ResourceBundle bundle = new PropertyResourceBundle(in);
            CACHE.put(baseName, bundle);
            return bundle;
        } catch (IOException e) {
            throw (MissingResourceException) new MissingResourceException("Can't read " + file, baseName, "").initCause(e);
        }
    }
}
