#!/usr/bin/env python3
"""Turns OpenKeeper's desktop source into source that Android can compile.

    port.py <OpenKeeper checkout> <output folder>

Every edit must find what it is looking for. If OpenKeeper changes underneath
one, the script stops and names it instead of building something subtly broken.
"""
import re
import shutil
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
PKG = "toniarts/openkeeper/"

# Desktop windows and tools
DROP = [
    "setup/", "tools/modelviewer/", "tools/hdtextures/", "tools/convert/Bf4Extractor.java",
    "utils/display/AwtDisplayModeProvider.java", "utils/display/Lwjgl2DisplayModeProvider.java",
    "utils/display/Lwjgl3DisplayModeProvider.java", "utils/display/SdlDisplayModeProvider.java",
]

KEEP = ["tools/modelviewer/Debug.java", "tools/modelviewer/DebugUtils.java"]

# Java parts that Android lacks -> stand-ins in app/src/main/java/okandroid
RENAMES = [
    (r"\bjava\.lang\.System\.Logger\b", "okandroid.log.Logger"),
    (r"(?<![\w.])System\.Logger\b", "okandroid.log.Logger"),
    (r"(?<![\w.])System\.getLogger\(", "okandroid.log.Logs.getLogger("),
    (r"\bjava\.awt\.", "okandroid.awt."),
    (r"\bjavax\.imageio\.", "okandroid.imageio."),
    (r"\bjavax\.sound\.sampled\.", "okandroid.sound."),
]


class PortError(Exception):
    pass


def replace(text, old, new, what):
    if text.count(old) != 1:
        raise PortError(f"{what}: expected once, found {text.count(old)} times:\n{old}")
    return text.replace(old, new)


def drop_method(text, signature, what):
    """Removes a method with its javadoc."""
    if text.count(signature) != 1:
        raise PortError(f"{what}: method not found once: {signature}")
    at = text.index(signature)
    start = text.rindex("\n", 0, at) + 1
    before = text[:start].rstrip()
    if before.endswith("*/"):
        start = before.rindex("/**")
        start = text.rindex("\n", 0, start) + 1
    depth, i = 0, text.index("{", at)
    while True:
        depth += {"{": 1, "}": -1}.get(text[i], 0)
        i += 1
        if depth == 0:
            return text[:start] + text[i:].lstrip("\n")


def drop_imports(text, *prefixes):
    for prefix in prefixes:
        text, n = re.subn(rf"^import {re.escape(prefix)}[^;]*;\n", "", text, flags=re.M)
        if not n:
            raise PortError(f"import {prefix} is gone")
    return text


def patch_main(t):
    w = "Main.java"
    t = drop_imports(t, "org.lwjgl.", "org.apache.logging.", "javax.swing.", "java.awt.", "javax.imageio.",
                     "toniarts.openkeeper.setup.", "com.jme3.app.state.VideoRecorderAppState", "java.net.URL",
                     "java.lang.reflect.InvocationTargetException")
    for m in ["public static void main(", "private static void parseArguments(", "private static boolean checkSetup(",
              "private static void setLookNFeel()", "private static void openFrameAndWait(",
              "public static BufferedImage[] getApplicationIcons()", "private static BufferedImage readIcon("]:
        t = drop_method(t, m, w)
    t = replace(t, "    private Main() {", """    /**
     * Android's way in, instead of main()
     */
    public static Main create(Map<String, String> arguments) {
        params = arguments;
        Main app = new Main();
        app.setPauseOnLostFocus(false);
        app.showSettings = false;
        initSettings(app);
        app.settings.setDisplayScaleMode(AppSettings.DISPLAY_SCALE_NATIVE_PIXELS);
        app.settings.setFrameRate(60);
        app.settings.setAudioRenderer(AppSettings.OPENAL);
        return app;
    }

    /**
     * The engine keeps what goes wrong in a queued task to itself, unless somebody asks for the result
     */
    @Override
    public <V> java.util.concurrent.Future<V> enqueue(java.util.concurrent.Callable<V> callable) {
        return super.enqueue(() -> {
            try {
                return callable.call();
            } catch (Exception ex) {
                logger.log(Level.ERROR, "A queued task failed!", ex);
                throw ex;
            }
        });
    }

    private Main() {""", w)
    t = replace(t, 'System.getProperty("user.home")', "okandroid.app.AppDirs.home()", w)
    # Debug output of desktop OpenGL
    a = t.index("        if (debug) {\n            ((GLRenderer)renderer)")
    b = t.index("        // Distribution locator")
    t = t[:a] + "        syncResolution();\n\n" + t[b:]
    # Recording to AVI
    a = t.index("                    // Recording video")
    b = t.index("                    // Nifty\n", a)
    t = t[:a] + t[b:]
    # Android has no XML schema validator, and it is only a developer's check
    a = t.index("                    List<Map.Entry<String, byte[]>> guiXmls")
    b = t.index("                    // Initialize persistent app states")
    t = t[:a] + t[b:]
    t = replace(t, "        super.reshape(w, h);\n    }", """        super.reshape(w, h);
        syncResolution();
    }

    /**
     * The screen decides the resolution, never the settings
     */
    private void syncResolution() {
        if (context != null) {
            Settings.getInstance().getAppSettings().setResolution(
                    Math.max(1, context.getFramebufferWidth()), Math.max(1, context.getFramebufferHeight()));
        }
    }""", w)
    t = replace(t, "            settings = Settings.getInstance().getAppSettings();\n            super.restart();",
                "            syncResolution();\n            settings = Settings.getInstance().getAppSettings();\n"
                "            super.restart();", w)
    a = t.index("        Path file = Paths.get(AssetsConverter.getAssetsFolder());")
    b = t.index("    @Override\n    public void simpleRender(")
    t = t[:a] + """        return okandroid.app.Bundles.get(Paths.get(AssetsConverter.getAssetsFolder()), baseName);
    }

""" + t[b:]
    return t


def patch_settings(t):
    w = "Settings.java"
    t = replace(t, 'System.getProperty("user.home")', "okandroid.app.AppDirs.home()", w)
    t = replace(t, 'System.getProperty("user.name")', '"Keeper"', w)
    t = replace(t, "        settings.setIcons(getApplicationIcons());\n", "", w)
    return drop_imports(t, "static toniarts.openkeeper.Main.getApplicationIcons")


def patch_utils(t):
    t = drop_imports(t, "java.lang.management.", "javax.management.")
    a = t.index("        try {\n            MBeanServer")
    b = t.index("        return 0;\n", a)
    return t[:a] + "        return okandroid.app.AppDirs.memoryGb();\n" + t[b + len("        return 0;\n"):]


def patch_model_loader(t):
    t = drop_method(t, "public static void main(", "KmfModelLoader.java")
    return drop_imports(t, "toniarts.openkeeper.tools.modelviewer.")


def patch_tgq_frame(t):
    """On Android position() returns a plain Buffer"""
    t, n = re.subn(r"(eaIdctPut\(|idctTransform\()(luma|dest)(\.position\()", r"\1(ByteBuffer) \2\3", t)
    t, m = re.subn(r"(IntBuffer\.wrap\((?:temp|block)\)\.position\()", r"(IntBuffer) \1", t)
    if (n, m) != (4, 3):
        raise PortError(f"TgqFrame.java: expected 4 and 3 buffer calls, found {n} and {m}")
    return t


def patch_loading_state(t):
    """The loading ran in a race with the render thread, which a PC wins and a phone loses"""
    w = "LoadingState.java"
    # Start loading when the state is set up, not from the constructor
    t = replace(t, "        loadingThread.start();\n", "", w)
    t = replace(t, "        setupTitleScreen();\n    }", "        setupTitleScreen();\n\n        loadingThread.start();\n    }", w)
    # Finish when the states that got attached while loading are set up as well. States get
    # set up at the start of a frame's update, so one whole update has to pass in between
    t = replace(t, "    private final Thread loadingThread;\n", """    private final Thread loadingThread;
    private volatile boolean loaded = false;
    private int updatesSinceLoaded = 0;
""", w)
    t = replace(t, "    public void update(float tpf) {\n\n    }", """    public void update(float tpf) {
        if (loaded && ++updatesSinceLoaded == 2) {
            app.enqueue(() -> {

                // Finally call the completion
                onLoadComplete();

                // Detach us
                app.getStateManager().detach(LoadingState.this);
            });
        }
    }""", w)
    a = t.index("            // Enqueue to the render thread")
    b = t.index("            });\n", a) + len("            });\n")
    return t[:a] + "            // The rest happens in update()\n            loaded = true;\n" + t[b:]


def patch_portal_effects(t):
    """Zay-ES looks up the container's type parameter, and on Android an array there isn't a Class"""
    w = "PortalEffectState.java"
    t = replace(t, "    private final class CreatureEntranceContainer extends EntityContainer<double[]> {",
                "    private static final class LastEntrance {\n        double time = Double.NaN;\n    }\n\n"
                "    private final class CreatureEntranceContainer extends EntityContainer<LastEntrance> {", w)
    t = replace(t, "protected double[] addObject", "protected LastEntrance addObject", w)
    t = replace(t, "double[] previous = {Double.NaN};", "LastEntrance previous = new LastEntrance();", w)
    t = replace(t, "updateObject(double[] previous", "updateObject(LastEntrance previous", w)
    t = replace(t, "removeObject(double[] previous", "removeObject(LastEntrance previous", w)
    return t.replace("previous[0]", "previous.time")


# Tests of the parts that the port leaves out or replaces
DROP_TESTS = ["tools/hdtextures/", "game/sound/AudioOutputTest.java", "tools/convert/map/EffectInspectorTest.java",
              "tools/convert/map/AnimatedTextureFramesTest.java", "tools/convert/map/SpriteEffectPlaybackTest.java",
              # These make objects without a constructor, with sun.reflect
              "game/state/MoviePathCaseTest.java", "game/controller/GameControllerPortalGemTest.java"]


def port_tests(upstream, out):
    """OpenKeeper's own tests, for the check build to run them on Android"""
    source = upstream / "src/test/java"
    names = []
    for file in sorted(source.rglob("*.java")):
        name = file.relative_to(source).as_posix()
        if any(name.removeprefix(PKG).startswith(d) for d in DROP_TESTS):
            continue
        text = file.read_text(encoding="utf-8").replace("\r\n", "\n")
        for pattern, new in RENAMES:
            text = re.sub(pattern, new, text)
        text = text.replace("InvocationHandler.invokeDefault(", "okandroid.app.TestsActivity.invokeDefault(")
        # On Android rewind() returns a plain Buffer
        text = re.sub(r"\(\(FloatBuffer\) (.+)\)\.duplicate\(\)\.rewind\(\)\.get\(",
                      r"((FloatBuffer) ((FloatBuffer) \1).duplicate().rewind()).get(", text)
        target = out / "tests/java" / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding="utf-8")
        if re.search(r"@(Test|ParameterizedTest|RepeatedTest|TestFactory)\b", text):
            names.append(name.removesuffix(".java").replace("/", "."))
    listing = out / "tests/resources/openkeeper-tests.txt"
    listing.parent.mkdir(parents=True, exist_ok=True)
    listing.write_text("\n".join(names) + "\n", encoding="utf-8")


def patch_end_game(t):
    """The on-screen button for the space key shows up when the game waits for it"""
    t = replace(t, "public final class EndGameState", "public class EndGameState", "EndGameState")
    return replace(t, "    @Override\n    public void cleanup() {",
                   "    /** The level is over, and the game waits for the space key */\n"
                   "    public boolean isWaitingForSpace() {\n        return reapers != null && levelEndShown;\n    }\n\n"
                   "    @Override\n    public void cleanup() {", "EndGameState")


EDITS = {
    "game/state/EndGameState.java": patch_end_game,
    # Playing on after the end leaves this state behind, and the next level's menu would offer a debriefing
    "game/state/PlayerState.java": lambda t: replace(
        t, "        GameResult result = new GameResult();\n",
        "        EndGameState ended = stateManager.getState(EndGameState.class);\n"
        "        if (ended != null) {\n            stateManager.detach(ended);\n        }\n"
        "        GameResult result = new GameResult();\n", "PlayerState"),
    "view/PortalEffectState.java": patch_portal_effects,
    "game/state/loading/LoadingState.java": patch_loading_state,
    # The loader thread uses the state manager, possibly before initialize() came around to set it
    "game/state/GameClientState.java": lambda t: replace(
        t, "        this.app = (Main) app;\n        this.campaignLevel",
        "        this.app = (Main) app;\n        this.stateManager = app.getStateManager();\n        this.campaignLevel", "GameClientState"),
    # 3084 lights make a texture 9253 wide, more than some phones can do
    "view/lighting/SceneLights.java": lambda t: replace(t, "MAX_LIGHTS = 3084;", "MAX_LIGHTS = 1000;", "SceneLights"),
    "video/tgq/TgqFrame.java": patch_tgq_frame,
    # On Android the engine draws in linear colours and converts them in a last step of its own
    "view/filter/PossessionGamma.java": lambda t: replace(replace(
        t, "return pixels.flip();", "return (ByteBuffer) pixels.flip();", "PossessionGamma"),
        "output == null ? renderer.isMainFrameBufferSrgb() : output.isSrgb()", "output == null || output.isSrgb()",
        "PossessionGamma"),
    "tools/convert/KmfModelLoader.java": patch_model_loader,
    "Main.java": patch_main,
    "game/data/Settings.java": patch_settings,
    "utils/Utils.java": patch_utils,
    "utils/SettingUtils.java": lambda t: replace(
        t, 'Paths.get("openkeeper.properties")', 'Paths.get(okandroid.app.AppDirs.home(), "openkeeper.properties")', "SettingUtils"),
    "tools/convert/AssetsConverter.java": lambda t: replace(
        t, 'Paths.get("").toAbsolutePath().toString()', "okandroid.app.AppDirs.home()", "AssetsConverter"),
    # Eight cores converting at once need more memory than a phone gives an app
    "tools/convert/conversion/ConversionTaskManager.java": lambda t: replace(
        t, "Runtime.getRuntime().availableProcessors()", "Math.min(3, Runtime.getRuntime().availableProcessors())", "ConversionTaskManager"),
    "utils/display/GraphicsBackend.java": lambda t: replace(drop_imports(
        t, "toniarts.openkeeper.setup."), "DKFolderSelector.class", "GraphicsBackend.class", "GraphicsBackend"),
    # A finger that lifted near the edge must not leave the map scrolling
    "view/PlayerCameraState.java": lambda t: replace(replace(
        t, "        updateEdgeScroll(tpf);\n", "", "PlayerCameraState edge scroll"),
        "private boolean isCameraInputAllowed()", "boolean isCameraInputAllowed()", "PlayerCameraState access"),
}

ASSET_EDITS = {
    # The view of a possessed creature, made for desktop OpenGL only
    "Shaders/PossessionGamma/Gamma.j3md": lambda t: replace(replace(
        t, "VertexShader GLSL150:", "VertexShader GLSL310 GLSL300 GLSL150:", "Gamma.j3md"),
        "FragmentShader GLSL150:", "FragmentShader GLSL310 GLSL300 GLSL150:", "Gamma.j3md"),
    "Shaders/PossessionGamma/Gamma.frag": lambda t: replace(
        t, "uniform sampler2D m_Frame;",
        "#ifdef GL_ES\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n#endif\nuniform sampler2D m_Frame;",
        "Gamma.frag"),
    # Light positions are read from a texture. In a vertex shader OpenGL ES reads
    # textures at low precision unless told otherwise, which would make lights jump
    "Shaders/DkLighting/Vertex.vert": lambda t: replace(replace(
        t, "#define DK_MAX_LIGHTS 3084", "#define DK_MAX_LIGHTS 1000", "Vertex.vert"),
        '#import "Common/ShaderLib/Instancing.glsllib"\n',
        "#ifdef GL_ES\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n#endif\n"
        '#import "Common/ShaderLib/Instancing.glsllib"\n', "Vertex.vert"),
}


def port(upstream, out):
    source = upstream / "src/main/java"
    if not source.is_dir():
        raise PortError(f"{upstream} is not an OpenKeeper checkout")
    shutil.rmtree(out, ignore_errors=True)
    done = set()
    for file in sorted(source.rglob("*.java")):
        name = file.relative_to(source).as_posix()
        short = name.removeprefix(PKG)
        if (any(short.startswith(d) for d in DROP) and short not in KEEP) or (HERE / "overlay" / name).exists():
            continue
        text = file.read_text(encoding="utf-8").replace("\r\n", "\n")
        if short in EDITS:
            text = EDITS[short](text)
            done.add(short)
        for pattern, new in RENAMES:
            text = re.sub(pattern, new, text)
        target = out / "java" / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding="utf-8")
    shutil.copytree(HERE / "overlay", out / "java", dirs_exist_ok=True)

    port_tests(upstream, out)

    shutil.copytree(upstream / "assets", out / "resources", ignore=shutil.ignore_patterns("Converted", "*.java"))
    for name, edit in ASSET_EDITS.items():
        file = out / "resources" / name
        file.write_text(edit(file.read_text(encoding="utf-8").replace("\r\n", "\n")), encoding="utf-8")
        done.add(name)
    missing = (EDITS.keys() | ASSET_EDITS.keys()) - done
    if missing:
        raise PortError(f"Files to edit are gone: {sorted(missing)}")
    print(f"Ported {sum(1 for _ in (out / 'java').rglob('*.java'))} source files to {out}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    try:
        port(Path(sys.argv[1]), Path(sys.argv[2]))
    except (PortError, ValueError) as e:
        sys.exit(f"OpenKeeper has changed in a way this port doesn't know: {e}")
