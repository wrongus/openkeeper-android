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
    for name in ("MainMenu", "GameHUD"):
        t = replace(t, f'"/Interface/{name}.xml"', f'toniarts.openkeeper.view.Portrait.layout("{name}")', w)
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
    # The screen may change its size meanwhile, when the phone turns or folds
    t = replace(t, "    private Node titleScreen;\n", "    private Node titleScreen;\n    private int shownWidth;\n    private int shownHeight;\n", w)
    t = replace(t, "        imageWidth = (int) (height * imageRatio);\n",
                "        shownWidth = width;\n        shownHeight = height;\n        imageWidth = (int) (height * imageRatio);\n", w)
    t = replace(t, "    @Override\n    public void update(float tpf) {", """    /**
     * Something on top of the picture has to follow it
     */
    protected void placeBars() {
    }

    @Override
    public void update(float tpf) {""", w)
    # Finish when the states that got attached while loading are set up as well. States get
    # set up at the start of a frame's update, so one whole update has to pass in between
    t = replace(t, "    private final Thread loadingThread;\n", """    private final Thread loadingThread;
    private volatile boolean loaded = false;
    private int updatesSinceLoaded = 0;
""", w)
    t = replace(t, "    public void update(float tpf) {\n\n    }", """    public void update(float tpf) {
        if (Main.getUserSettings().getAppSettings().getWidth() != shownWidth
                || Main.getUserSettings().getAppSettings().getHeight() != shownHeight) {
            app.getGuiNode().detachChild(titleScreen);
            setupTitleScreen();
            placeBars();
        }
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
              "tools/convert/map/AnimatedTextureFramesTest.java", "tools/convert/map/SpriteEffectPlaybackTest.java"]


def port_tests(upstream, out):
    """OpenKeeper's own tests, for the check build to run them on Android"""
    source = upstream / "src/test/java"
    names = []
    for file in sorted(source.rglob("*.java")):
        name = file.relative_to(source).as_posix()
        if any(name.removeprefix(PKG).startswith(d) for d in DROP_TESTS):
            continue
        text = file.read_text(encoding="utf-8").replace("\r\n", "\n")
        if "import sun.reflect." in text:
            print(f"Left out {name}, Android has no sun.reflect")
            continue
        for pattern, new in RENAMES:
            text = re.sub(pattern, new, text)
        text = text.replace("InvocationHandler.invokeDefault(", "okandroid.app.TestsActivity.invokeDefault(")
        # Android has no folder with the assets, they are in the app
        text = re.sub(r'Files\.readString\(Path\.of\("assets(/[^"]+)"\)\)',
                      r'new String(okandroid.app.TestsActivity.class.getResourceAsStream("\1").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)', text)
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
    t = replace(t, "FastMath.tan(camera.getFov() * FastMath.DEG_TO_RAD / 2f)", "toniarts.openkeeper.view.Portrait.reach(camera)", "EndGameState")
    return replace(t, "    @Override\n    public void cleanup() {",
                   "    /** The level is over, and the game waits for the space key */\n"
                   "    public boolean isWaitingForSpace() {\n        return reapers != null && levelEndShown;\n    }\n\n"
                   "    @Override\n    public void cleanup() {", "EndGameState")


# Saving and loading, see overlay/toniarts/openkeeper/game/state/SavedGames.java

def patch_game_loop(t):
    """Tells when it really stands still, and can go on with a saved game instead of starting a new one"""
    t = replace(t, "    public void pause() {\n", """    private volatile boolean resting;
    private volatile boolean restored;

    public IGameLogicUpdatable getLogic() {
        return gameLoopManager;
    }

    /** Whether the pause has taken effect, or the loop has not started yet */
    public boolean isResting() {
        return resting || loop.getState() == Thread.State.NEW;
    }

    /** The logic has been started already, before it got saved */
    public void setRestored() {
        restored = true;
    }

    public void pause() {
""", "GameLoop pause")
    t = replace(t, "            gameLoopManager.start();\n",
                "            if (!restored) {\n                gameLoopManager.start();\n            }\n", "GameLoop start")
    return replace(t, "                                pauseFlag.wait();\n",
                   "                                resting = true;\n                                try {\n"
                   "                                    pauseFlag.wait();\n                                } finally {\n"
                   "                                    resting = false;\n                                }\n", "GameLoop wait")


def patch_task_manager(t):
    return replace(t, "    @Override\n    public Task getTaskById(long taskId) {\n", """    /** Leaves out what comes from a save and can't be gone on with */
    public void forget(java.util.Collection<?> tasks) {
        java.util.function.Predicate<Task> gone = task -> tasks.contains(task)
                || task instanceof AbstractObjectiveTask nested && tasks.contains(nested.getCurrentTask());
        for (Task task : List.copyOf(tasksByIds.values())) {
            if (gone.test(task)) {
                if (task instanceof AbstractTask known) {
                    for (ICreatureController creature : known.getAssignees()) {
                        try {
                            known.unassign(creature);
                        } catch (RuntimeException e) {
                            // It lacks what it needs for that, too
                        }
                    }
                }
                tasksByIds.remove(task.getId());
            }
        }
        taskQueues.values().forEach(queue -> queue.removeIf(gone));
        fetchCrateTasks.values().removeIf(gone);
        roomTasks.values().forEach(points -> points.keySet().retainAll(tasksByIds.keySet()));
    }

    @Override
    public Task getTaskById(long taskId) {
""", "TaskManager")


def patch_loop_manager(t):
    return replace(t, "    public void pause() {\n", """    private boolean restored;

    /** Leaves out what can't be gone on with, whoever is at it finds something else to do */
    public void forgetTasks(java.util.Collection<?> tasks) {
        ((toniarts.openkeeper.game.task.TaskManager) gameController.getTaskManager()).forget(tasks);
    }

    /** All that a save has to hold */
    public Object[] getSavedParts() {
        List<Object> parts = new ArrayList<>();
        parts.add(gameController);
        parts.add(payDaySystem);
        for (GameLoop loop : loops) {
            parts.add(loop.getLogic());
        }
        return parts.toArray();
    }

    /** Waits until the paused game stands still, and finishes what the player has begun */
    public void settle() throws InterruptedException {
        for (int i = 0; !loops.stream().allMatch(GameLoop::isResting); i++) {
            if (i > 1000) {
                throw new IllegalStateException("The game does not pause");
            }
            Thread.sleep(10);
        }
        gameLogicThread.runQueuedActions();
        for (int i = 0; i < 600; i++) {
            ((toniarts.openkeeper.game.controller.GameWorldController) gameController.getGameWorldController()).processRoomActions();
        }
    }

    /** The game comes from a save. What it has done at its start is not to be done again */
    public void setRestored() {
        restored = true;
        loops.forEach(GameLoop::setRestored);
    }

    private void listenAgain() {
        for (IPlayerController player : gameController.getPlayerControllers().values()) {
            player.getCreatureControl().start(gameService.getServerEntityData());
        }
        for (IGameLogicUpdatable updatable : gameLogicThread.getUpdatables()) {
            if (updatable instanceof KeeperAiSystem ai) {
                ai.start();
            }
        }
    }

    public void pause() {
""", "GameLoopManager pause").replace("    public void start() {\n",
        "    public void start() {\n        if (restored) {\n            listenAgain();\n        }\n", 1)


def patch_server_state(t):
    what = "GameServerState"
    for field in ("IKwdFile kwdFile", "CampaignLevel levelObject", "GameSessionServerService gameService", "MapListener mapListener",
                  "PlayerActionListener playerActionListener", "SpecialListener specialListener"):
        t = replace(t, f"    private final {field}", f"    final {field}", what)
    t = replace(t, "    private GameLoopManager game;\n", "    volatile GameLoopManager game;\n    java.util.List<SavedGames.Who> startPlayers;\n", what)
    t = replace(t, "        // Start loading game\n", "        startPlayers = SavedGames.describe(players);\n\n        // Start loading game\n", what)
    # The players' data goes out once all who listen are known, and the save is in
    send = "            gameService.sendGameData(game.getGameController().getLevelInfo().getPlayers().values());\n"
    t = replace(t, send, "", what)
    return replace(t, "            // Nullify the thread object\n",
                   "            SavedGames.restoreServer(GameServerState.this);\n" + send + "\n            // Nullify the thread object\n", what)


def patch_session(t):
    return replace(t, "    private static void createLocalGame(IKwdFile kwdFile, AppStateManager", """    /** Goes on with a saved level. The players are null for a campaign level */
    public static void createSavedGame(IKwdFile kwdFile, List<Keeper> keepers, AppStateManager stateManager, Main app, @Nullable CampaignLevel campaignLevel) {
        LocalGameSession gameSession = new LocalGameSession();
        List<ClientInfo> clients = new ArrayList<>();
        for (Keeper keeper : keepers != null ? keepers : List.of(new Keeper(false, PLAYER_ID))) {
            ClientInfo clientInfo = new ClientInfo(0, null, clients.size());
            clientInfo.setName(Utils.getMainTextResourceBundle().getString("58"));
            clientInfo.setKeeper(keeper);
            clientInfo.setReady(true);
            clients.add(clientInfo);
        }
        stateManager.attach(new GameClientState(kwdFile, PLAYER_ID, clients, gameSession, app, campaignLevel));
        stateManager.attach(new GameServerState(kwdFile, keepers, campaignLevel != null, gameSession, campaignLevel));
    }

    private static void createLocalGame(IKwdFile kwdFile, AppStateManager""", "LocalGameSession")


def patch_fog(t):
    return replace(t, "    public void addTilesDirtyListener(", """    /** What the player has seen so far */
    public Object[] getSavedParts() {
        return new Object[]{state, seenEnemies, scriptRevealedTiles, pendingTaggedTiles};
    }

    /** Lets those know who decide by it what to show. The map itself is not built yet */
    public void setRestored() {
        List<Point> seen = new ArrayList<>();
        for (int x = 0; x < mapData.getWidth(); x++) {
            for (int y = 0; y < mapData.getHeight(); y++) {
                seen.add(new Point(x, y));
            }
        }
        Point[] points = seen.toArray(new Point[0]);
        for (Consumer<Point[]> listener : additionalTilesDirtyListeners) {
            listener.accept(points);
        }
    }

    public void addTilesDirtyListener(""", "FogOfWarController")


def patch_kwd_file(t):
    t = replace(t, "    private final String basePath;\n", "    private final String basePath;\n    private String fileName;\n", "KwdFile")
    t = replace(t, "    private KwdFile(String basePath, Path file, boolean load) {\n",
                "    private KwdFile(String basePath, Path file, boolean load) {\n"
                "        String name = file.getFileName().toString();\n"
                "        fileName = name.contains(\".\") ? name.substring(0, name.lastIndexOf('.')) : name;\n", "KwdFile")
    return replace(t, "    private static Path getKwdFile(String basePath, String file) {",
                   "    /** Without the ending */\n    public String getFileName() {\n        return fileName;\n    }\n\n"
                   "    private static Path getKwdFile(String basePath, String file) {", "KwdFile")


def patch_player_screen(t):
    """The game menu's load and save pages were there, just without function"""
    what = "PlayerScreenController"
    for old, new in [
        ("    private enum PauseMenuState {", "    enum PauseMenuState {"),
        ("    private PauseMenuSettings pauseMenuSettings;\n", "    private PauseMenuSettings pauseMenuSettings;\n    private SavedGamesPage savedGames;\n"),
        ("        buttonFlasher.update(tpf);\n", "        buttonFlasher.update(tpf);\n        if (savedGames != null) {\n            savedGames.update();\n        }\n"),
        ("        Element optionsMenu = getPauseMenuScreen().findElementById(\"optionsMenu\");\n        MenuPage page",
         "        if (SavedGames.isBusy()) {\n            return;\n        }\n"
         "        if (savedGames != null) {\n            savedGames.hide();\n        } else if (state != null) {\n            savedGames = new SavedGamesPage(state.app, this);\n        }\n"
         "        Element optionsMenu = getPauseMenuScreen().findElementById(\"optionsMenu\");\n        MenuPage page"),
        ("""        buildSavedGamesList(page.columnOne);
        buildTextLabel(NOT_IMPLEMENTED_TEXT, "textNormal", page.columnOne);
        addContinueAndBack""",
         """        Element list = buildSavedGamesList(page.columnOne);
        savedGames.show(list, null, buildTextLabel(" ", "textNormal", page.columnOne));
        page.items.add(new GameMenu("i-load", "${menu.143}", "loadGame()", page.columnTwo));
        page.items.add(new GameMenu("i-quit", "Delete", "deleteGame()", page.columnTwo));
        addContinueAndBack"""),
        ("""        buildSavedGamesList(page.columnOne);
        buildTextLabel("${menu.1393}", "textNormal", page.columnOne);
        new TextFieldBuilder""",
         """        Element list = buildSavedGamesList(page.columnOne);
        buildTextLabel("${menu.1393}", "textNormal", page.columnOne);
        Element name = new TextFieldBuilder"""),
        ("""            {
                width("60%");
            }
        }.build(page.columnOne);
        buildTextLabel(NOT_IMPLEMENTED_TEXT, "textNormal", page.columnOne);
""", """            {
                width("90%");
                height("40px");
            }
        }.build(page.columnOne);
        savedGames.show(list, name, buildTextLabel(" ", "textNormal", page.columnOne));
        page.items.add(new GameMenu("i-save", "${menu.201}", "saveGame()", page.columnTwo));
"""),
        ("""    private static void buildTextLabel(String text, String labelStyle, Element parent) {
        new LabelBuilder""", """    private static Element buildTextLabel(String text, String labelStyle, Element parent) {
        return new LabelBuilder"""),
        ("""    private static void buildSavedGamesList(Element parent) {
        // There is no saved games storage yet, so the list is always empty
""", "    private static Element buildSavedGamesList(Element parent) {\n"),
        ("""        Element list = new ListBoxBuilder("savedGames") {
            {
                width("60%");
                displayItems(4);
                selectionModeSingle();
                optionalVerticalScrollbar();
                hideHorizontalScrollbar();
            }""", """        // Rows as high as those of the keyboard setup, for fingers
        Element list = new ControlBuilder("savedGames", "table") {
            {
                parameter("vertical", "on");
                parameter("displayItems", "5");
                parameter("selection", "Single");
                parameter("forceSelection", "false");
                parameter("colCount", "2");
                parameter("col0", "${menu.1544};65;java.lang.String;#32050c30");
                parameter("col1", "Saved;35;java.lang.String;#32050c30");
                width("90%");
            }"""),
        ("import de.lessvoid.nifty.controls.listbox.builder.ListBoxBuilder;\n", ""),
        # The upright interface has a second one
        ("""        Element panel = hud.findElementById("bottomBackgroundPanel");
        panel.getRenderer(ImageRenderer.class).getImage().setImageMode(
                new CompoundImageMode(new FullImageAreaProvider(), new FitHeightRepeatStrategy()));
""", """        for (String id : new String[]{"bottomBackgroundPanel", "bottomBackgroundPanelTop"}) {
            Element panel = hud.findElementById(id);
            if (panel != null) {
                panel.getRenderer(ImageRenderer.class).getImage().setImageMode(
                        new CompoundImageMode(new FullImageAreaProvider(), new FitHeightRepeatStrategy()));
            }
        }
"""),
        ("        ListBoxScrollbarControl.enableFor(list);\n    }\n", "        ListBoxScrollbarControl.enableFor(list);\n        return list;\n    }\n"),
        ("    private void buildMainPage(MenuPage page) {", "".join(
            "    public void %s() {\n        savedGames.%s();\n    }\n\n" % names for names in [
                ("saveGame", "save"), ("saveGameConfirmed", "saveNow"), ("loadGame", "load"), ("loadGameConfirmed", "loadNow"),
                ("deleteGame", "delete"), ("deleteGameConfirmed", "deleteNow")]) + "    private void buildMainPage(MenuPage page) {"),
    ]:
        t = replace(t, old, new, what)
    return t


def patch_main_menu_screen(t):
    what = "MainMenuScreenController"
    t = replace(t, '        handlers.put("myPetDungeon", this::unlockMPDMaps);\n',
                '        handlers.put("myPetDungeon", this::unlockMPDMaps);\n        handlers.put("loadSavedGame", this::showLoadGameScreen);\n', what)
    return replace(t, "    @Override\n    public void newCampaign() {", """    private void showLoadGameScreen() {
        savedGames = SavedGames.list();
        ListBox<TableRow> table = screen.findNiftyControl("savedGamesTable", ListBox.class);
        table.clear();
        for (int i = 0; i < savedGames.size(); i++) {
            SavedGames.Info info = savedGames.get(i);
            table.addItem(new TableRow(i, info.title(), SavedGames.date(info), SavedGames.played(info)));
        }
    }

    public void loadGame() {
        List<TableRow> rows = screen.findNiftyControl("savedGamesTable", ListBox.class).getSelection();
        if (rows.isEmpty()) {
            showError("${menu.143}", savedGames.isEmpty() ? "There are no saved games yet." : "Please select a saved game first.");
            return;
        }
        SavedGames.load(state.app, savedGames.get(rows.get(0).getIndex()).file(), problem -> {
            if (problem != null) {
                state.app.enqueue(() -> showError("${menu.143}", "Sorry, this saved game does not work."));
            }
        });
    }

    @Override
    public void newCampaign() {""", what).replace("    protected void showError(", "    private List<SavedGames.Info> savedGames = List.of();\n\n    protected void showError(", 1)


# Holding the phone upright, see overlay/toniarts/openkeeper/view/Portrait.java

def patch_loading_bar(t):
    """With black above and below the picture, the bar was too low by that much"""
    height = "(Main.getUserSettings().getAppSettings().getHeight() - imageHeight) / 2"
    t = replace(t, f"imageHeight - ({height} + imageHeight", f"imageHeight + {height} - (imageHeight", "loading bar")
    # Also place them anew when the picture moves
    if "progressBars" in t:
        clear = "        progressBars.forEach(this.app.getGuiNode()::detachChild);\n        progressBars.clear();\n"
    else:
        clear = "        if (progressBar != null) {\n            this.app.getGuiNode().detachChild(progressBar);\n        }\n"
        t = replace(t, "new Quad(0, imageHeight * BAR_HEIGHT)", "new Quad(imageWidth * BAR_WIDTH * progress / 100f, imageHeight * BAR_HEIGHT)", "loading bar")
    return replace(t, "        super.initialize(stateManager, app);\n", "        super.initialize(stateManager, app);\n        placeBars();\n    }\n\n"
                   "    @Override\n    protected void placeBars() {\n" + clear, "loading bar")


def patch_cinematic(t):
    for fov in ("fov", "entry.getFov()"):
        t = replace(t, f"cam.setFrustumPerspective({fov},", "cam.setFrustumPerspective(toniarts.openkeeper.view.Portrait.fov("
                    f"{fov}, toniarts.openkeeper.view.Portrait.OLD_SCREEN, cam),", "Cinematic")
    return t


def patch_movie(t):
    """Movies fill the screen or get bars at the top and bottom, but not as much of them as here"""
    t = replace(t, "        boolean squareScreen", "        int screenHeight = height;\n"
                "        if (toniarts.openkeeper.view.Portrait.isOn()) {\n"
                "            height = Math.min(height, Math.round(width / toniarts.openkeeper.view.Portrait.OLD_SCREEN));\n        }\n"
                "        boolean squareScreen", "MovieState")
    return replace(t, "        movieScreen.setMaterial(", "        movieScreen.setLocalTranslation(0, (screenHeight - height) / 2, 0);\n"
                   "        movieScreen.setMaterial(", "MovieState")


def patch_map_layout(t):
    """The backdrop has frames painted on it, so all of the full screen map keeps its shape"""
    what = "MapLayout"
    t = replace(t, "    private final float scaleY;\n", "    private final float scaleY;\n    private final float top;\n", what)
    t = replace(t, "        scaleY = screenHeight / REFERENCE_HEIGHT;\n",
                "        boolean portrait = toniarts.openkeeper.view.Portrait.isOn();\n"
                "        scaleY = portrait ? Math.min(scaleX, screenHeight / REFERENCE_HEIGHT) : screenHeight / REFERENCE_HEIGHT;\n"
                "        top = portrait ? (screenHeight - REFERENCE_HEIGHT * scaleY) / 2 : 0;\n", what)
    return replace(t, "new Rect(x * scaleX, y * scaleY,", "new Rect(x * scaleX, top + y * scaleY,", what)


def patch_map_view(t):
    """Black around the full screen map. Nothing else clears the screen while it is open"""
    what = "FullscreenMapView"
    t = replace(t, "    private final Geometry backdrop;\n", "    private final Geometry black;\n    private final Geometry backdrop;\n", what)
    t = replace(t, "        backdrop = quad(", "        Material dark = new Material(assetManager, \"Common/MatDefs/Misc/Unshaded.j3md\");\n"
                "        dark.setColor(\"Color\", com.jme3.math.ColorRGBA.Black);\n"
                "        black = quad(\"Black\", dark, false);\n        backdrop = quad(", what)
    return replace(t, "        place(backdrop,", "        place(black, new MapLayout.Rect(0, 0, layout.getScreenWidth(), screenHeight), screenHeight);\n"
                   "        place(backdrop,", what)


EDITS = {
    "game/state/loading/SingleBarLoadingState.java": patch_loading_bar,
    "game/state/loading/MultiplayerLoadingState.java": patch_loading_bar,
    "cinematics/Cinematic.java": patch_cinematic,
    "video/MovieState.java": patch_movie,
    "view/minimap/MapLayout.java": patch_map_layout,
    "view/minimap/FullscreenMapView.java": patch_map_view,
    "view/PlayerCamera.java": lambda t: replace(
        t, "cam.setFrustumPerspective(fov,", "cam.setFrustumPerspective(Portrait.fov(fov, 1, cam),", "PlayerCamera"),
    "view/PossessionCameraState.java": lambda t: replace(
        t, "cam.setFrustumPerspective(45,", "cam.setFrustumPerspective(Portrait.fov(45, 1, cam),", "PossessionCameraState"),
    "utils/GameLoop.java": patch_game_loop,
    "game/state/loop/GameLoopManager.java": patch_loop_manager,
    "game/task/TaskManager.java": patch_task_manager,
    "game/logic/GameLogicManager.java": lambda t: replace(
        t, "    private void runQueuedActions() {", "    public IGameLogicUpdatable[] getUpdatables() {\n        return updatables;\n    }\n\n"
        "    public void runQueuedActions() {", "GameLogicManager"),
    "game/controller/GameWorldController.java": lambda t: replace(
        t, "    void processRoomActions() {", "    public void processRoomActions() {", "GameWorldController"),
    "game/state/GameServerState.java": patch_server_state,
    "game/state/session/LocalGameSession.java": patch_session,
    "game/state/MainMenuState.java": lambda t: replace(
        t, "    public void startLevel(String type) {\n", "    public void startLevel(String type) {\n        SavedGames.forget();\n", "MainMenuState"),
    "game/state/lobby/LobbyState.java": lambda t: replace(
        t, "        IKwdMap map = mapSelector.getMap(mapName);\n",
        "        toniarts.openkeeper.game.state.SavedGames.forget();\n        IKwdMap map = mapSelector.getMap(mapName);\n", "LobbyState"),
    "game/state/MainMenuScreenController.java": patch_main_menu_screen,
    "game/state/PlayerScreenController.java": patch_player_screen,
    "view/fogofwar/FogOfWarController.java": patch_fog,
    "view/PlayerMapViewState.java": lambda t: replace(
        t, "                    fogOfWarController.seedLevelStart();\n",
        "                    fogOfWarController.seedLevelStart();\n"
        "                    toniarts.openkeeper.game.state.SavedGames.restoreFog(fogOfWarController);\n", "PlayerMapViewState"),
    "tools/convert/map/KwdFile.java": patch_kwd_file,
    "game/state/EndGameState.java": patch_end_game,
    # Playing on after the end leaves this state behind, and the next level's menu would offer a debriefing
    # While a save is being written the level must stand still
    "game/state/PlayerState.java": lambda t: replace(replace(
        t, "    public void setPaused(boolean paused) {\n",
        "    public void setPaused(boolean paused) {\n        if (SavedGames.isBusy()) {\n            return;\n        }\n", "PlayerState"),
        "        GameResult result = new GameResult();\n",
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
    "view/PlayerCameraState.java": lambda t: replace(replace(replace(
        t, "        loadCameraStartLocation();\n        // Add listener\n",
        "        loadCameraStartLocation();\n        toniarts.openkeeper.game.state.SavedGames.restoreCamera(app.getCamera());\n"
        "        // Add listener\n", "PlayerCameraState start"),
        "        updateEdgeScroll(tpf);\n", "", "PlayerCameraState edge scroll"),
        "private boolean isCameraInputAllowed()", "boolean isCameraInputAllowed()", "PlayerCameraState access"),
}

LOAD_SCREEN = """    <screen id="loadSavedGame" controller="toniarts.openkeeper.game.state.MainMenuScreenController">
        <layer childLayout="vertical">
            <panel childLayout="center" height="14%" align="center" valign="center">
                <text style="menuTitleText" text="${menu.143}" />
            </panel>

            <panel width="95%" childLayout="horizontal" align="center" valign="center">
                <panel childLayout="vertical" align="center" valign="top">
                    <control id="savedGamesTable" name="table" vertical="on" displayItems="10"
                             selection="Single" forceSelection="false" colCount="3"
                             col0="${menu.1544};50;java.lang.String;#32050c30"
                             col1="Saved;32;java.lang.String;#32050c30"
                             col2="Played;18;java.lang.String;#00752430"
                    />
                </panel>
            </panel>

            <panel childLayout="horizontal" align="center" valign="bottom">
                <control name="okButton" click="loadGame()" />
                <control name="cancelButton" click="goToScreen(singlePlayer)" />
            </panel>
        </layer>
    </screen>
</nifty>"""

ASSET_EDITS = {
    "Interface/MainMenu.xml": lambda t: replace(replace(
        t, '<text id="loadGame" style="menuText" text="${menu.145}" align="center" />',
        '<text id="loadGame" style="menuText" text="${menu.145}" align="center">\n                        <interact onClick="goToScreen(loadSavedGame)" />\n'
        '                    </text>', "MainMenu.xml"), "</nifty>", LOAD_SCREEN, "MainMenu.xml"),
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


def element(text, start, what):
    """The whole XML element that begins with this"""
    if text.count(start) != 1:
        raise PortError(f"{what}: expected once, found {text.count(start)} times:\n{start}")
    at = text.index(start)
    depth = 0
    for tag in re.compile(r"<!--.*?-->|<(/?)\w[^>]*?(/?)>", re.S).finditer(text, at):
        if tag[0].startswith("<!--"):
            continue
        depth += -1 if tag[1] else 0 if tag[2] else 1
        if depth == 0:
            return text[at:tag.end()]
    raise PortError(f"{what}: no end of {start}")


def screen(text, name, edit):
    old = element(text, f'<screen id="{name}"', name)
    return text.replace(old, edit(old))


def portrait_hud(t):
    """The upper bar gets a second line, and the tabs go below the map instead of next to it"""
    def hud(t):
        w = "GameHUD.xml, hud"
        tooltip = element(t, '<control name="auto-scroll-text" id="tooltip"', w)
        t = replace(t, tooltip, "", w)
        upper = element(t, '<panel height="72px" width="100%"', w)
        t = replace(t, upper, upper + f"""
            <panel height="28px" width="100%" backgroundColor="#000c" childLayout="horizontal" paddingLeft="10px" paddingRight="10px">
                {tooltip}
            </panel>""", w)

        old = element(t, '<panel id="bottomPanel"', w)
        bar = element(old, '<panel height="64px" width="100%" childLayout="horizontal"', w)
        back = element(old, '<panel id="bottomBackgroundPanel"', w)
        parts = {name: element(old, start, w) for name, start in {
            "map": '<panel height="100%" width="230px"', "buttons": '<panel childLayout="horizontal" height="64px">',
            "messages": '<panel id="systemMessages"', "tabs": '<control name="customTabGroup"',
            "fight": '<panel height="64px" childLayout="horizontal">',
            "reaper": '<panel childLayout="center" align="center" valign="center" height="*" width="100%">'}.items()}
        # Folding it away moves it down by 156, which leaves the map and the tabs' upper edge
        new = f"""<panel id="bottomPanel" height="440px" width="100%" align="left" valign="bottom" childLayout="overlay">
                <panel childLayout="vertical" width="100%" height="100%">
                    {bar}
                    <panel height="156px" width="100%" childLayout="horizontal" padding="6px,0px,6px,0px">
                        <panel width="230px" />
                        {replace(back, "bottomBackgroundPanel", "bottomBackgroundPanelTop", w)}
                    </panel>
                    {bar}
                    <panel height="156px" width="100%" childLayout="horizontal" padding="6px,0px,6px,0px">
                        {back}
                    </panel>
                </panel>
                <panel childLayout="vertical" width="100%" height="100%">
                    <panel childLayout="horizontal" width="100%" height="220px">
                        {parts["map"]}
                        <panel childLayout="vertical" width="*" height="100%">
                            <panel childLayout="horizontal" width="100%" height="64px" paddingLeft="10px">
                                {parts["buttons"]}
                                {parts["messages"]}
                            </panel>
                            <panel childLayout="horizontal" width="100%" height="*">
                                <panel childLayout="vertical" width="138px" height="100%" paddingLeft="10px" paddingTop="46px">
                                    {parts["fight"]}
                                </panel>
                                <panel childLayout="vertical" width="*" height="100%">
                                    {parts["reaper"]}
                                </panel>
                            </panel>
                        </panel>
                    </panel>
                    <panel childLayout="vertical" width="100%" height="220px">
                        {parts["tabs"]}
                    </panel>
                </panel>
            </panel>"""
        t = replace(t, old, new, w)

        t = replace(t, 'id="statistics" x="5%" y="5%" height="90%" width="90%"', 'id="statistics" x="0" y="5%" height="90%" width="100%"', w)
        return t

    def possession(t):
        w = "GameHUD.xml, possession"
        upper = element(t, '<panel height="72px" width="100%" align="left" valign="top"', w)
        bar = element(upper, '<panel height="65%" width="100%"', w)
        gold = element(upper, '<panel childLayout="horizontal" valign="center" height="64px">', w)
        attacks = element(upper, '<panel width="*" childLayout="horizontal" valign="center" id="creature-attacks"', w)
        return replace(t, upper, replace(replace(upper, gold, "", w), attacks, "", w) + f"""
            <panel height="72px" width="100%" align="left" valign="top" childLayout="center">
                {bar}
                <panel width="100%" childLayout="horizontal">
                    <panel width="6px" />
                    {gold}
                    {attacks}
                </panel>
            </panel>""", w)

    new = screen(screen(t, "hud", hud), "possession", possession)
    ids = [set(re.findall(r'\bid="([^"]+)"', x)) for x in (t, new)]
    if ids[1] - ids[0] != {"bottomBackgroundPanelTop"} or ids[0] - ids[1]:
        raise PortError(f"GameHUD.xml: parts got lost or doubled: {ids[0] ^ ids[1]}")
    return new


def portrait_controls(t):
    """The game menu's columns go below each other"""
    w = "MyControls.xml"
    old = element(t, '<panel childLayout="vertical" backgroundColor="#0008"', w)
    new = old
    for a, b in [
        ('height="*" align="left" valign="top" childLayout="horizontal" padding="5px" childClip="true"',
         'height="*" align="left" valign="top" childLayout="vertical" padding="5px" childClip="true"'),
        ('id="#columnOne" width="50%"', 'id="#columnOne" width="100%" height="62%"'),
        ('id="#columnTwo" width="50%"', 'id="#columnTwo" width="100%" height="38%"'),
        ('height="90px" align="left" valign="bottom" childLayout="horizontal"', 'height="170px" align="left" valign="bottom" childLayout="vertical"'),
        ('id="#navigationColumnOne" width="50%" height="100%"', 'id="#navigationColumnOne" width="100%" height="50%"'),
        ('id="#navigationColumnTwo" width="50%" height="100%"', 'id="#navigationColumnTwo" width="100%" height="50%"')]:
        new = replace(new, a, b, w)
    return replace(t, old, new, w)


def portrait_menu(t):
    """What is next to each other goes below each other"""
    def edits(what, *pairs):
        def edit(t):
            for a, b in pairs:
                t = replace(t, a, b, "MainMenu.xml, " + what)
            return t
        return edit

    t = screen(t, "skirmishLobby", edits(
        "skirmishLobby",
        ('<panel width="95%" childLayout="horizontal" align="center" valign="center">', '<panel width="95%" childLayout="vertical" align="center" valign="center">'),
        ('id="playersPanel" width="66%" childLayout="vertical" align="center" valign="top" paddingRight="5%"',
         'id="playersPanel" width="100%" childLayout="vertical" align="center" valign="top"'),
        ('<panel width="*" childLayout="vertical" align="center" valign="top">', '<panel width="100%" childLayout="vertical" align="center" valign="top" paddingTop="16px">'),
        ('<panel width="95%" childLayout="horizontal" align="center" valign="center" paddingTop="10px">',
         '<panel width="95%" height="*" childLayout="vertical" align="center" valign="center" paddingTop="10px">'),
        ('<panel width="66%" childLayout="vertical" align="center" valign="center" paddingRight="5%">',
         '<panel width="100%" height="*" childLayout="vertical" align="center" valign="center">'),
        ('<panel width="*" childLayout="vertical" align="center" valign="top" id="multiplayerMapControl">',
         '<panel width="100%" childLayout="vertical" align="center" valign="top" id="multiplayerMapControl">')))
    t = screen(t, "skirmishMapSelect", edits(
        "skirmishMapSelect",
        ('id="skirmishPanel" width="95%" childLayout="horizontal"', 'id="skirmishPanel" width="95%" childLayout="vertical"'),
        ('id="mapsPanel" width="66%" childLayout="vertical" align="center" valign="top" paddingRight="5%"',
         'id="mapsPanel" width="100%" childLayout="vertical" align="center" valign="top"'),
        ('<panel width="*" childLayout="vertical" align="center" valign="top">', '<panel width="100%" childLayout="vertical" align="center" valign="top" paddingTop="16px">')))

    def graphics(t):
        w = "MainMenu.xml, optionsGraphics"
        t = replace(t, '<panel childLayout="horizontal" height="*" valign="center" align="center">',
                    '<panel childLayout="vertical" width="100%" height="*" valign="center" align="center">', w)
        t = replace(t, '<panel childLayout="vertical" align="left" valign="top" padding="10px">',
                    '<panel childLayout="vertical" width="100%" align="left" valign="top" padding="10px">', w)
        t = replace(t, '<panel childLayout="vertical" align="right" valign="top" padding="10px">',
                    '<panel childLayout="vertical" width="100%" align="left" valign="top" padding="10px">', w)
        for start in (" DK II unfinished extras", " Make HD textures"):
            t = replace(t, f'<text style="menuTextSmall" text="{start}', f'<text style="menuTextSmall" width="*" wrap="true" textHAlign="left" text="{start}', w)
        return t
    return screen(t, "optionsGraphics", graphics)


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
    for name, edit in {"GameHUD": portrait_hud, "MainMenu": portrait_menu, "MyControls": portrait_controls}.items():
        interface = out / "resources/Interface"
        text = edit((interface / f"{name}.xml").read_text(encoding="utf-8"))
        if name != "MyControls":
            text = replace(text, "Interface/MyControls.xml", "Interface/MyControlsPortrait.xml", name)
        (interface / f"{name}Portrait.xml").write_text(text, encoding="utf-8")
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
