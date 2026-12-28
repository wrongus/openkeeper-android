package okandroid.app;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import com.jme3.app.state.AbstractAppState;
import com.jme3.app.state.AppState;
import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLocator;
import com.jme3.asset.AssetManager;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.PointLight;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import de.lessvoid.nifty.Nifty;
import de.lessvoid.nifty.controls.ListBox;
import de.lessvoid.nifty.controls.TextField;
import de.lessvoid.nifty.elements.Element;
import de.lessvoid.nifty.screen.Screen;
import de.lessvoid.nifty.screen.ScreenController;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import okandroid.awt.image.BufferedImage;
import okandroid.imageio.ImageIO;
import okandroid.log.Logger;
import okandroid.log.Logs;
import okandroid.sound.AudioFormat;
import okandroid.sound.SourceDataLine;
import toniarts.openkeeper.game.network.NetworkClient;
import toniarts.openkeeper.game.network.NetworkServer;
import toniarts.openkeeper.game.state.EndGameState;
import toniarts.openkeeper.game.state.MainMenuState;
import toniarts.openkeeper.game.state.PlayerScreenController;
import toniarts.openkeeper.game.state.PlayerState;
import toniarts.openkeeper.game.state.SavedGames;
import toniarts.openkeeper.game.state.loading.SingleBarLoadingState;
import toniarts.openkeeper.view.Portrait;

/**
 * Only in the "check" build, which runs on an emulator without any game files:
 * tries as much of the game as is possible without them, and logs what fails.
 */
public final class CheckActivity extends GameActivity {

    interface Step {

        void run() throws Exception;
    }

    private record Named(String name, Step step) {
    }

    private final ArrayDeque<Named> steps = new ArrayDeque<>();
    private int frame;
    private int failures;
    private String last;
    private String current = "frames";

    @Override
    public void initialize() {
        // The title screen loads the game in a thread of its own and would quit for lack of it. Reading
        // from this pipe, which nobody writes to, keeps that thread waiting
        java.io.File texts = new java.io.File(AppDirs.home(), "assets/Converted/Interface/Texts");
        texts.mkdirs();
        attempt("hold the title screen", () -> {
            java.io.File pipe = new java.io.File(texts, "Text.properties");
            if (!pipe.exists()) {
                android.system.Os.mkfifo(pipe.getPath(), 0600);
            }
        });
        attempt("engine start", super::initialize);
        app.getAssetManager().registerLocator("", Placeholders.class);

        Nifty nifty = app.getNifty();
        add("main menu", () -> {
            nifty.setGlobalProperties(new Properties());
            nifty.getGlobalProperties().setProperty("MULTI_CLICK_TIME", "1");
            nifty.getGlobalProperties().setProperty("VERSION", "check");
            for (String name : new String[]{"menu", "speech", "mpd1", "mpd2", "mpd3", "mpd4", "mpd5", "mpd6"}) {
                nifty.addResourceBundle(name, new NumberedTexts());
            }
            MainMenuState state = new MainMenuState(false, app.getAssetManager(), app);
            app.getStateManager().attach(state);
            nifty.addXml(getClass().getResourceAsStream(Portrait.layout("MainMenu")));
            queueScreens(nifty);
        });
        add("in-game interface", () -> {
            nifty.registerScreenController(new PlayerScreenController(null, nifty));
            nifty.addXml(getClass().getResourceAsStream(Portrait.layout("GameHUD"))); // Showing it takes a running game
        });
        if (Portrait.isOn()) { // A second round, only for what is different
            titlePicture();
            savedGames(nifty);
            upright(nifty);
            add("done", () -> Logs.write(Logger.Level.INFO, "Check", "FINISHED with " + failures + " failures", null));
            return;
        }
        loading();
        add("server and client", this::network);
        add("movie sound", CheckActivity::sound);
        shaders();
        add("possession effect", () -> {
            toniarts.openkeeper.view.filter.PossessionGamma gamma = new toniarts.openkeeper.view.filter.PossessionGamma(app.getAssetManager());
            gamma.setEffect(toniarts.openkeeper.tools.convert.map.Creature.GammaEffect.VAMPIRE_RED);
            app.getViewPort().addProcessor(gamma);
        });
        levelEnd();
        savedGames(nifty);
        add("main menu again", () -> {
            app.getGuiNode().detachAllChildren(); // The title screen would cover it
            nifty.gotoScreen("start");
        });
        updates();
        controller();
        for (int i = 0; i < 6; i++) {
            add("wait", () -> { });
        }
        add("done", () -> Logs.write(Logger.Level.INFO, "Check", "FINISHED with " + failures + " failures", null));
    }

    private final List<String> seen = new ArrayList<>();

    private void queueScreens(Nifty nifty) {
        ArrayDeque<Named> more = new ArrayDeque<>();
        for (String screen : nifty.getAllScreensName()) {
            // These show maps or a lobby, which take real game files
            if (!seen.contains(screen) && !screen.endsWith("MapSelect")
                    && !List.of("multiplayer", "multiplayerLocal", "skirmishLobby", "selectCampaignLevel", "briefing", "debriefing").contains(screen)) {
                seen.add(screen);
                more.add(new Named("screen " + screen, () -> nifty.gotoScreen(screen)));
            }
        }
        while (!more.isEmpty()) {
            steps.addFirst(more.removeLast());
        }
    }

    private void add(String name, Step step) {
        steps.add(new Named(name, step));
    }

    private void attempt(String name, Step step) {
        current = name;
        try {
            step.run();
            Logs.write(Logger.Level.INFO, "Check", "ok: " + name, null);
        } catch (Throwable e) {
            fail(name, e);
        }
    }

    private void fail(String name, Throwable e) {
        failures++;
        if (e.toString().equals(last)) {
            return;
        }
        last = e.toString();
        Logs.write(Logger.Level.ERROR, "Check", "FAILED: " + name, e);
    }

    @Override
    public void update() {
        try {
            bridge.watchTextFields(input.getPresses());
            bridge.refresh(); // Like the real game does, the on-screen buttons follow it
            app.update();
        } catch (Throwable e) {
            fail("frame after " + current, e);
        }
        if (++frame % 8 == 0 && !steps.isEmpty()) {
            Named next = steps.poll();
            attempt(next.name, next.step);
        }
    }

    @Override
    public void handleError(String message, Throwable thrown) {
        fail(message, thrown);
    }

    private final List<String> loadingProblems = new ArrayList<>();
    private volatile boolean loadingDone;

    /** A phone's order of things: loading is quick, the frames in between are slow. */
    private void loading() {
        add("loading screen", () -> {
            AppState loadedState = new AbstractAppState() { };
            app.getStateManager().attach(new SingleBarLoadingState(app, "Check loading") {
                @Override
                public void onLoad() {
                    if (assetManager == null || stateManager == null || inputManager == null) {
                        loadingProblems.add("loading began before the state was set up");
                    }
                    setProgress(0.5f);
                    app.enqueue(() -> {
                        Thread.sleep(400);
                        return null;
                    });
                    app.getStateManager().attach(loadedState);
                }

                @Override
                public void onLoadComplete() {
                    if (!loadedState.isInitialized()) {
                        loadingProblems.add("loading ended before the new state was set up");
                    }
                    loadingDone = true;
                }
            });
            Thread.sleep(400);
        });
        for (int i = 0; i < 3; i++) {
            add("wait", () -> { });
        }
        add("loading screen's order", () -> {
            if (!loadingDone || !loadingProblems.isEmpty()) {
                throw new IllegalStateException("done: " + loadingDone + ", problems: " + loadingProblems);
            }
        });
    }

    private volatile boolean spacePressed;

    /** The end of a level asks for the space key, so there has to be a button for it. */
    private void levelEnd() {
        EndGameState end = new EndGameState(null) {
            @Override
            public void initialize(com.jme3.app.state.AppStateManager stateManager, com.jme3.app.Application app) {
            }

            @Override
            public boolean isInitialized() {
                return true;
            }

            @Override
            public boolean isWaitingForSpace() {
                return true;
            }

            @Override
            public void update(float tpf) {
            }

            @Override
            public void cleanup() {
            }
        };
        add("level end", () -> {
            app.getInputManager().addMapping("check space", new KeyTrigger(KeyInput.KEY_SPACE));
            app.getInputManager().addListener((ActionListener) (name, pressed, tpf) -> spacePressed |= pressed, "check space");
            app.getStateManager().attach(end);
        });
        add("wait", () -> Thread.sleep(1000));
        add("wait", () -> Thread.sleep(1000));
        add("press the debriefing button", () -> runOnUiThread(() -> {
            ArrayList<View> found = new ArrayList<>();
            getWindow().getDecorView().findViewsWithText(found, "Debriefing", View.FIND_VIEWS_WITH_TEXT);
            if (found.size() == 1 && found.get(0).isShown()) {
                found.get(0).performClick();
            }
        }));
        add("wait", () -> Thread.sleep(1000));
        add("wait", () -> { });
        add("debriefing button presses space", () -> {
            app.getStateManager().detach(end);
            if (!spacePressed) {
                throw new IllegalStateException("The space key did not arrive");
            }
        });
    }

    /** The game's own takes a running game */
    public static final class NoController implements ScreenController {

        @Override
        public void bind(Nifty nifty, Screen screen) {
        }

        @Override
        public void onStartScreen() {
        }

        @Override
        public void onEndScreen() {
        }
    }

    /** The load and save pages with a few made-up saves. What is behind them is tested in TestsActivity */
    private void savedGames(Nifty nifty) {
        AtomicReference<PlayerScreenController> menu = new AtomicReference<>();
        add("load game screen", () -> {
            fakeSaves();
            app.getGuiNode().detachAllChildren(); // The title screen would cover it
            nifty.gotoScreen("loadSavedGame");
        });
        pages("load-screen");
        add("load game screen's list", () -> {
            ListBox<?> table = nifty.getCurrentScreen().findNiftyControl("savedGamesTable", ListBox.class);
            expect(3, table.itemCount());
        });
        add("load page", () -> {
            Field unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            unsafe.setAccessible(true);
            PlayerState state = (PlayerState) unsafe.getType().getMethod("allocateInstance", Class.class)
                    .invoke(unsafe.get(null), PlayerState.class);
            Field stateApp = PlayerState.class.getDeclaredField("app");
            stateApp.setAccessible(true);
            stateApp.set(state, app);
            menu.set(new PlayerScreenController(state, nifty));
            try (InputStream in = getClass().getResourceAsStream(Portrait.layout("GameHUD"))) {
                String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                nifty.addXml(new ByteArrayInputStream(xml.replace(PlayerScreenController.class.getName() + "\"", NoController.class.getName() + "\"")
                        .getBytes(StandardCharsets.UTF_8)));
            }
            nifty.gotoScreen("hud");
        });
        add("wait", () -> { });
        add("open the load page", () -> {
            nifty.getScreen("hud").findElementById("optionsMenu").setVisible(true);
            menu.get().pauseMenuNavigate("LOAD", null, null, null);
        });
        add("wait", () -> { });
        add("select a save", () -> {
            nifty.getScreen("hud").findNiftyControl("savedGames", ListBox.class).selectItemByIndex(1);
            menu.get().update(0.01f);
        });
        pages("load-page");
        add("ask for deleting", () -> menu.get().deleteGame());
        pages("delete-page");
        add("delete", () -> menu.get().deleteGameConfirmed());
        add("wait", () -> { });
        add("open the save page", () -> {
            expect(2, SavedGames.list().size());
            menu.get().pauseMenuNavigate("SAVE", null, null, null);
        });
        add("wait", () -> { });
        add("select another save", () -> {
            nifty.getScreen("hud").findNiftyControl("savedGames", ListBox.class).selectItemByIndex(1);
            menu.get().update(0.01f);
            expect("Level 3: Stand-in", nifty.getScreen("hud").findNiftyControl("saveGameName", TextField.class).getRealText());
        });
        pages("save-page");
        add("tap the name", () -> {
            Element field = nifty.getScreen("hud").findElementById("saveGameName");
            float scale = view().getWidth() / (float) app.getContext().getSettings().getWidth();
            float x = (field.getX() + field.getWidth() / 2f) * scale;
            float y = (field.getY() + field.getHeight() / 2f) * scale;
            Logs.write(Logger.Level.INFO, "Check", "Tap at " + x + ", " + y + ", scale " + scale, null);
            tap(x, y);
        });
        for (int i = 0; i < 8; i++) {
            add("wait", () -> Thread.sleep(200));
        }
        pages("name-prompt");
        add("enter a name", () -> runOnUiThread(() -> {
            for (View root : WindowInspector.getGlobalWindowViews()) {
                EditText text = find(root, EditText.class);
                if (text != null) {
                    text.setText("My dungeon");
                    text.onEditorAction(EditorInfo.IME_ACTION_DONE);
                }
            }
        }));
        for (int i = 0; i < 4; i++) {
            add("wait", () -> Thread.sleep(200));
        }
        add("the name arrived", () -> Logs.write(Logger.Level.INFO, "Check", input.getPresses() + " presses, pointer at "
                + app.getInputManager().getCursorPosition() + " of " + app.getContext().getSettings().getHeight() + ", focus "
                + nifty.getCurrentScreen().getFocusHandler(), null));
        add("the name arrived", () -> expect("My dungeon",
                nifty.getScreen("hud").findNiftyControl("saveGameName", TextField.class).getRealText()));
        add("save without a level", () -> menu.get().saveGame());
        pages("save-page-2");
    }

    /** What is on the screen has to be on it completely, and the buttons next to each other */
    private void upright(Nifty nifty) {
        add("interface", () -> nifty.getScreen("hud").findElementById("optionsMenu").setVisible(false));
        pages("hud");
        add("upright interface fits", () -> {
            int width = app.getContext().getSettings().getWidth();
            int height = app.getContext().getSettings().getHeight();
            if (width >= height) {
                throw new IllegalStateException("The screen is " + width + " x " + height);
            }
            Screen hud = nifty.getScreen("hud");
            List<Element> parts = new ArrayList<>();
            for (String id : new String[]{"manaButton", "goldButton", "tooltip", "middle", "minimapImage", "toggleButton", "systemMessages",
                "tabs-hud"}) {
                Element part = hud.findElementById(id);
                if (part.getWidth() <= 0 || part.getHeight() <= 0 || part.getX() < 0 || part.getY() < 0
                        || part.getX() + part.getWidth() > width || part.getY() + part.getHeight() > height) {
                    throw new IllegalStateException(id + " is outside: " + place(part) + " of " + width + " x " + height);
                }
                for (Element other : parts) {
                    if (part.getX() < other.getX() + other.getWidth() && other.getX() < part.getX() + part.getWidth()
                            && part.getY() < other.getY() + other.getHeight() && other.getY() < part.getY() + part.getHeight()) {
                        throw new IllegalStateException(id + " at " + place(part) + " covers " + other.getId() + " at " + place(other));
                    }
                }
                parts.add(part);
            }
        });
        add("inside a creature", () -> nifty.gotoScreen("possession"));
        pages("possession");
    }

    private static String place(Element e) {
        return e.getX() + ", " + e.getY() + ", " + e.getWidth() + " x " + e.getHeight();
    }

    /** It has to follow the screen, which begins sideways and may fold */
    private void titlePicture() {
        com.jme3.system.AppSettings size = toniarts.openkeeper.Main.getUserSettings().getAppSettings();
        add("title picture", () -> pictureFits(app.getContext().getSettings().getWidth(), app.getContext().getSettings().getHeight()));
        add("turn the screen", () -> size.setResolution(1600, 720));
        add("title picture sideways", () -> pictureFits(1600, 720));
        add("turn it back", () -> size.setResolution(app.getContext().getSettings().getWidth(), app.getContext().getSettings().getHeight()));
        add("title picture upright", () -> pictureFits(app.getContext().getSettings().getWidth(), app.getContext().getSettings().getHeight()));
        add("only the title picture", () -> nifty().gotoScreen("empty"));
        pages("title");
    }

    private Nifty nifty() {
        return app.getNifty();
    }

    private void pictureFits(int width, int height) {
        com.jme3.scene.Spatial picture = app.getGuiNode().getChild("TitleScreen");
        com.jme3.bounding.BoundingBox box = (com.jme3.bounding.BoundingBox) picture.getWorldBound();
        float left = box.getCenter().x - box.getXExtent();
        float bottom = box.getCenter().y - box.getYExtent();
        boolean fills = Math.abs(box.getXExtent() * 2 - width) < 2 || Math.abs(box.getYExtent() * 2 - height) < 2;
        if (!fills || left < -1 || bottom < -1 || Math.abs(box.getCenter().x - width / 2f) > 2 || Math.abs(box.getCenter().y - height / 2f) > 2) {
            throw new IllegalStateException("The picture is at " + box + " on " + width + " x " + height);
        }
    }

    /** Holds still for a picture, see tools/check.sh */
    private void pages(String page) {
        String name = Portrait.isOn() ? "upright-" + page : page;
        for (int i = 0; i < 3; i++) {
            add("wait", () -> { });
        }
        add("look at " + name, () -> { });
        add("wait", () -> Thread.sleep(10_000));
    }

    private View view() {
        return getWindow().getDecorView();
    }

    private void tap(float x, float y) {
        runOnUiThread(() -> {
            long now = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
            down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            view().dispatchTouchEvent(down);
            MotionEvent up = MotionEvent.obtain(now, now + 60, MotionEvent.ACTION_UP, x, y, 0);
            up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            view().postDelayed(() -> view().dispatchTouchEvent(up), 60);
        });
    }

    private static <T> T find(View view, Class<T> type) {
        if (type.isInstance(view)) {
            return type.cast(view);
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                T found = find(group.getChildAt(i), type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void fakeSaves() {
        File folder = new File(AppDirs.home(), "saves");
        folder.mkdirs();
        for (int i = 1; i < 4; i++) {
            try (DataOutputStream out = new DataOutputStream(new FileOutputStream(new File(folder, i + ".save")))) {
                out.writeInt(0x4F4B5347);
                out.writeInt(1);
                out.writeUTF("Level " + i + ": Stand-in");
                out.writeLong(System.currentTimeMillis() - i * 5_000_000L);
                out.writeInt(i * 1500);
                out.writeUTF("Level" + i);
                out.writeUTF("Level");
                out.writeInt(i);
                out.writeUTF("");
                out.writeInt(0);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** Reads answers like GitHub's. */
    private void updates() {
        add("updates", () -> {
            String mine = "a".repeat(40);
            String built = "b".repeat(40);
            String url = "https://github.com/me/app/releases/download/build-12/OpenKeeper-12.apk";
            String release = "{\"tag_name\":\"build-12\",\"name\":\"0.8.3\",\"body\":\"OpenKeeper source: " + built + "\",\"assets\":["
                    + "{\"browser_download_url\":\"https://example.com/other.apk\"},{\"browser_download_url\":\"" + url + "\"}]}";
            String commits = "[" + commit("c".repeat(40), "Newest (#7)\\n\\nLonger text") + "," + commit(built, "Built") + ","
                    + commit(mine, "Mine") + "]";
            expect(new Updates(12, "0.8.3", url, java.util.List.of("Newest"), false), Updates.parse("me/app", mine, release, commits));
            // The builds before this feature don't tell what they are made from
            expect(new Updates(12, "0.8.3", url, java.util.List.of("Newest", "Built"), false),
                    Updates.parse("me/app", mine, release.replace("source", "x"), commits));
            expect(new Updates(12, "build 12", null, java.util.List.of("Newest", "Built", "Mine"), true),
                    Updates.parse("you/app", "d".repeat(40), release.replace("source", "x").replace("0.8.3", "Build 12"), commits));
        });
    }

    private static String commit(String sha, String message) {
        return "{\"sha\":\"" + sha + "\",\"commit\":{\"message\":\"" + message + "\"}}";
    }

    private static void expect(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new IllegalStateException("expected " + expected + " but got " + actual);
        }
    }

    private volatile boolean clicked;
    private float pointerBefore;

    /** What Android sends for a controller has to reach the game as a mouse and keys. */
    private void controller() {
        add("controller connects", () -> {
            app.getInputManager().addMapping("check click", new com.jme3.input.controls.MouseButtonTrigger(0));
            app.getInputManager().addListener((ActionListener) (name, pressed, tpf) -> clicked |= pressed, "check click");
            app.getInputManager().setCursorVisible(true);

            // Two pictures of 16 x 32: the first is red with a blue bottom, the second green
            java.nio.IntBuffer data = BufferUtils.createIntBuffer(2 * 16 * 32);
            for (int i = 0; i < data.capacity(); i++) {
                data.put(i, i < 16 * 4 ? 0xFF0000FF : i < 16 * 32 ? 0xFFFF0000 : 0xFF00FF00);
            }
            com.jme3.cursors.plugins.JmeCursor cursor = new com.jme3.cursors.plugins.JmeCursor();
            cursor.setNumImages(2);
            cursor.setWidth(16);
            cursor.setHeight(32);
            cursor.setxHotSpot(0);
            cursor.setyHotSpot(32);
            cursor.setImagesData(data);
            android.graphics.Bitmap[] pictures = PointerView.pictures(cursor);
            if (pictures.length != 2 || pictures[0].getPixel(3, 0) != 0xFFFF0000 || pictures[0].getPixel(3, 31) != 0xFF0000FF
                    || pictures[1].getPixel(3, 3) != 0xFF00FF00) {
                throw new IllegalStateException("The pointer's pictures are wrong");
            }
            app.getInputManager().setMouseCursor(cursor);
            pad(KeyEvent.KEYCODE_BUTTON_THUMBR);
        });
        add("wait", () -> Thread.sleep(300));
        add("controller moves the pointer", () -> {
            pointerBefore = app.getInputManager().getCursorPosition().x;
            stick(0.9f);
        });
        add("wait", () -> { });
        add("controller clicks", () -> {
            stick(0);
            pad(KeyEvent.KEYCODE_BUTTON_A);
        });
        add("wait", () -> Thread.sleep(300));
        add("wait", () -> { });
        add("controller arrived", () -> {
            float x = app.getInputManager().getCursorPosition().x;
            if (!clicked || x < pointerBefore + 5 || pointerBefore < 100) {
                throw new IllegalStateException("clicked: " + clicked + ", pointer from " + pointerBefore + " to " + x);
            }
        });
    }

    private void pad(int keyCode) {
        runOnUiThread(() -> {
            for (int action : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
                long now = android.os.SystemClock.uptimeMillis();
                dispatchKeyEvent(new KeyEvent(now, now, action, keyCode, 0, 0, -1, 0, 0, android.view.InputDevice.SOURCE_GAMEPAD));
            }
        });
    }

    private void stick(float right) {
        runOnUiThread(() -> {
            long now = android.os.SystemClock.uptimeMillis();
            MotionEvent.PointerProperties id = new MotionEvent.PointerProperties();
            MotionEvent.PointerCoords axes = new MotionEvent.PointerCoords();
            axes.setAxisValue(MotionEvent.AXIS_Z, right);
            dispatchGenericMotionEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_MOVE, 1, new MotionEvent.PointerProperties[]{id},
                    new MotionEvent.PointerCoords[]{axes}, 0, 0, 1, 1, 0, 0, android.view.InputDevice.SOURCE_JOYSTICK, 0));
        });
    }

    private void network() throws Exception {
        NetworkServer server = new NetworkServer("check", 7575);
        server.start();
        NetworkClient client = new NetworkClient("localhost", 7575);
        client.start();
        for (int i = 0; i < 50 && !client.getClient().isConnected(); i++) {
            Thread.sleep(100);
        }
        boolean connected = client.getClient().isConnected();
        client.close();
        server.close();
        if (!connected) {
            throw new IOException("The client did not get a connection");
        }
    }

    private static void sound() throws Exception {
        SourceDataLine line = new SourceDataLine();
        AudioFormat format = new AudioFormat(22050, 16, 2, true, false);
        line.open(format, 22050);
        line.start();
        byte[] silence = new byte[22050 * 4];
        int done = 0;
        for (int i = 0; i < 300 && done < silence.length; i++) {
            done += line.write(silence, done, Math.min(line.available(), silence.length - done));
            Thread.sleep(10);
        }
        long position = line.getMicrosecondPosition();
        line.drain();
        line.close();
        if (done < silence.length || position <= 0) {
            throw new IOException("Wrote " + done + ", position " + position);
        }
    }

    private void shaders() {
        AssetManager assets = app.getAssetManager();
        for (String def : new String[]{"MatDefs/DkLighting/Vertex.j3md", "MatDefs/DkLighting/Flat.j3md", "MatDefs/UnitFlower.j3md",
            "MatDefs/Gui/ProgressIndicator.j3md", "MatDefs/Video/MovieMaterial.j3md", "Shaders/PossessionGamma/Gamma.j3md",
            "MatDefs/LightingSprite.j3md", "Common/MatDefs/Misc/Unshaded.j3md", "Common/MatDefs/Misc/Particle.j3md",
            "Common/MatDefs/Light/Lighting.j3md"}) {
            add("shader " + def, () -> compile(new Material(assets, def)));
            add("options of " + def, () -> {
                // One after the other, so that they add up like in the game
                List<MatParam> params = new ArrayList<>(new Material(assets, def).getMaterialDef().getMaterialParams());
                boolean own = !def.startsWith("Common") && !def.contains("Sprite");
                for (MatParam p : params) {
                    if (own || Arrays.asList("DiffuseMap", "ColorMap", "VertexColor", "UseMaterialColors", "VertexLighting", "NumberOfTiles",
                            "Speed", "UseVertexColor", "Color", "Texture", "UseInstancing", "NormalMap", "SpecularMap",
                            "AlphaDiscardThreshold").contains(p.getName())) {
                        attempt("shader " + def + " with " + p.getName(), () -> {
                            Material m = new Material(assets, def);
                            if (p.getName().equals("NumberOfBones")) {
                                m.setInt("NumberOfBones", 40);
                                m.setParam("BoneMatrices", VarType.Matrix4Array, matrices(40));
                            } else if (!set(m, p)) {
                                return;
                            }
                            compile(m);
                        });
                    }
                }
            });
        }
    }

    private static Matrix4f[] matrices(int count) {
        Matrix4f[] all = new Matrix4f[count];
        Arrays.setAll(all, i -> new Matrix4f());
        return all;
    }

    private static boolean set(Material m, MatParam p) {
        Object value = switch (p.getVarType()) {
            case Boolean -> true;
            case Int -> 1;
            case Float -> 0.5f;
            case Vector2 -> new Vector2f(1, 1);
            case Vector3 -> new Vector3f(1, 1, 1);
            case Vector4 -> p.getName().contains("Color") ? ColorRGBA.White : new Vector4f(1, 1, 1, 1);
            case Matrix4 -> new Matrix4f();
            case Texture2D -> new Texture2D(new Image(Image.Format.RGBA8, 1, 1, BufferUtils.createByteBuffer(4), ColorSpace.Linear));
            default -> null;
        };
        if (value == null) {
            return false;
        }
        if (value instanceof Texture2D texture) {
            m.setTexture(p.getName(), texture);
        } else {
            m.setParam(p.getName(), p.getVarType(), value);
        }
        return true;
    }

    private void compile(Material m) {
        Geometry box = new Geometry("box", new Box(1, 1, 1));
        box.setMaterial(m);
        box.addLight(new AmbientLight());
        box.addLight(new PointLight(Vector3f.UNIT_Y, 10));
        box.updateGeometricState();
        app.getRenderManager().setCamera(app.getCamera(), false);
        m.preload(app.getRenderManager(), box);
    }

    /** Every text there could be. */
    public static final class NumberedTexts extends ListResourceBundle {

        @Override
        protected Object[][] getContents() {
            Object[][] texts = new Object[4000][];
            for (int i = 0; i < texts.length; i++) {
                texts[i] = new Object[]{String.valueOf(i), "Text " + i};
            }
            return texts;
        }
    }

    /** Stands in for the converted pictures and fonts. */
    public static final class Placeholders implements AssetLocator {

        @Override
        public void setRootPath(String rootPath) {
        }

        @Override
        public AssetInfo locate(AssetManager manager, AssetKey key) {
            String name = key.getName();
            byte[] data;
            try {
                if (name.endsWith(".fnt") || name.endsWith("Default.png")) {
                    try (InputStream in = CheckActivity.class.getResourceAsStream(
                            "/Interface/Fonts/Default" + name.substring(name.length() - 4))) {
                        data = in.readAllBytes();
                    }
                } else if (name.endsWith(".png")) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    BufferedImage picture = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
                    for (int i = 0; i < 256 * 256; i++) {
                        picture.setRGB(i % 256, i / 256, 0x503010 + (i / 16 % 16) * 0x0A0A05);
                    }
                    ImageIO.write(picture, "png", out);
                    data = out.toByteArray();
                } else {
                    return null;
                }
            } catch (IOException e) {
                return null;
            }
            return new AssetInfo(manager, key) {
                @Override
                public InputStream openStream() {
                    return new ByteArrayInputStream(data);
                }
            };
        }
    }
}
