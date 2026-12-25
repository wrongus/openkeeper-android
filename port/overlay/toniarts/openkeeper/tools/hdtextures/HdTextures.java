package toniarts.openkeeper.tools.hdtextures;

import java.nio.file.Path;
import java.util.function.BiConsumer;

/** The HD textures come from a PC program (Real-ESRGAN), so the phone never has any. */
public final class HdTextures {

    public static final Path TOOLS_DIR = Path.of("hd-textures");
    public static final int SCALE = 4;
    public static final String MANIFEST_NAME = ".hd-textures.properties";

    private HdTextures() {
    }

    public static boolean convert(boolean on, Path source, Path dest, Path toolsDir, BiConsumer<Integer, Integer> progress) {
        return false;
    }
}
