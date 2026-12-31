package toniarts.openkeeper.view;

import com.jme3.app.state.AppStateManager;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import de.lessvoid.nifty.controls.NiftyInputControl;
import de.lessvoid.nifty.controls.TextField;
import de.lessvoid.nifty.elements.Element;
import de.lessvoid.nifty.screen.Screen;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import okandroid.input.GestureMouseInput;
import okandroid.input.TouchGestures;
import okandroid.log.Logger;
import okandroid.log.Logs;
import toniarts.openkeeper.Main;
import toniarts.openkeeper.game.data.Settings;
import toniarts.openkeeper.game.state.EndGameState;
import toniarts.openkeeper.game.state.PlayerState;
import toniarts.openkeeper.utils.WorldUtils;

/**
 * What the touch controls need from the running game: what is on the screen
 * right now, and a way to move the camera under the fingers.
 */
public final class TouchBridge implements GestureMouseInput.Game, GestureMouseInput.CameraControl {

    /** The zoom moves in the game's own fixed steps of about 5.5 % */
    private static final float ZOOM_STEP = FastMath.log(256f / 242f);

    private static final float SCROLL_SPEED = 10;

    private volatile Main app;
    private volatile boolean dragSelects;
    private volatile TouchGestures.Mode lastMode = TouchGestures.Mode.MENU;
    private volatile boolean toolActive;
    private volatile boolean levelEnded;
    private float zoomLeft;
    private volatile BiConsumer<String, Consumer<String>> prompt;
    private int lastPresses;
    private int framesToLook;

    public void setApp(Main app) {
        this.app = app;
    }

    /** The on-screen switch: one finger marks an area instead of moving the map */
    public void setDragSelects(boolean dragSelects) {
        this.dragSelects = dragSelects;
    }

    public TouchGestures.Mode getLastMode() {
        return lastMode;
    }

    /** Whether a room, spell, trap or such is picked and waits to be placed */
    public boolean isToolActive() {
        return toolActive;
    }

    @Override
    public boolean isLevelEnded() {
        return levelEnded;
    }

    /** Call on the game's thread now and then, the on-screen buttons follow it */
    public void refresh() {
        TouchGestures.Mode before = lastMode;
        if (mode() != before) {
            Logs.write(Logger.Level.INFO, "TouchBridge", "Now controlling " + lastMode, null);
        }
        EndGameState end = state(EndGameState.class);
        levelEnded = end != null && end.isWaitingForSpace();
        PlayerInteractionState interaction = lastMode == TouchGestures.Mode.MAP ? interaction() : null;
        toolActive = interaction != null
                && interaction.getInteractionState().getType() != PlayerInteractionState.InteractionState.Type.NONE;
    }

    /** @param prompt gets a field's text, and where the new one goes. It is called on the game's thread */
    public void setTextPrompt(BiConsumer<String, Consumer<String>> prompt) {
        this.prompt = prompt;
    }

    /** Asks for the text when a text field is pressed. Call on the game's thread every frame */
    public void watchTextFields(int presses) {
        if (presses != lastPresses) {
            lastPresses = presses;
            framesToLook = 3; // Let the interface have it first
        }
        Main main = app;
        if (framesToLook == 0 || --framesToLook > 0 || main == null || prompt == null || main.getNifty() == null) {
            return;
        }
        Screen screen = main.getNifty().getCurrentScreen();
        if (screen == null || screen.getTopMostPopup() != null) {
            return;
        }
        Vector2f pointer = main.getInputManager().getCursorPosition();
        int y = main.getContext().getSettings().getHeight() - (int) pointer.y;
        for (Element layer : screen.getLayerElements()) {
            TextField field = textFieldAt(layer, (int) pointer.x, y);
            if (field != null) {
                prompt.accept(field.getRealText(), text -> main.enqueue(() -> field.setText(text)));
                return;
            }
        }
    }

    private static TextField textFieldAt(Element element, int x, int y) {
        if (!element.isVisible()) {
            return null;
        }
        NiftyInputControl control = element.getAttachedInputControl();
        TextField field = control == null ? null : control.getNiftyControl(TextField.class);
        if (field != null) {
            return element.isEnabled() && element.isMouseInsideElement(x, y) ? field : null;
        }
        for (Element child : element.getChildren()) {
            field = textFieldAt(child, x, y);
            if (field != null) {
                return field;
            }
        }
        return null;
    }

    /** Opens the game menu, which also stops the game's clock, for when the player leaves the app */
    public void pauseGame() {
        PlayerState player = state(PlayerState.class);
        if (mode() == TouchGestures.Mode.MAP && player != null && !player.isPaused()) {
            player.getScreen().pauseMenu();
        }
    }

    private <T extends com.jme3.app.state.AppState> T state(Class<T> type) {
        Main main = app;
        AppStateManager states = main == null ? null : main.getStateManager();
        T state = states == null ? null : states.getState(type);
        return state != null && state.isInitialized() && state.isEnabled() ? state : null;
    }

    private PlayerInteractionState interaction() {
        return state(PlayerInteractionState.class);
    }

    @Override
    public TouchGestures.Mode mode() {
        // Pausing and opening the full screen map both switch the interaction off
        TouchGestures.Mode mode = TouchGestures.Mode.MENU;
        if (state(PossessionInteractionState.class) != null) {
            // The game menu opens over this view, too
            PlayerState player = state(PlayerState.class);
            if (player == null || !player.isPaused()) {
                mode = TouchGestures.Mode.POSSESSION;
            }
        } else if (interaction() != null) {
            mode = TouchGestures.Mode.MAP;
        }
        lastMode = mode;
        return mode;
    }

    @Override
    public boolean isOnGui(float x, float y) {
        PlayerState player = state(PlayerState.class);
        if (player == null || player.getScreen() == null) {
            return true;
        }

        // The same test the game does for the mouse: the middle of the HUD shows the dungeon
        Element view = player.getScreen().getGuiConstraint();
        int px = (int) x;
        int py = app.getContext().getSettings().getHeight() - (int) y;
        if (!view.isVisible() || !view.isMouseInsideElement(px, py)) {
            return true;
        }
        for (Element child : view.getChildren()) {
            if (child.isVisible() && child.isMouseInsideElement(px, py)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean dragSelects() {
        PlayerInteractionState interaction = interaction();
        if (interaction == null) {
            return false;
        }
        return switch (interaction.getInteractionState().getType()) {
            case ROOM, SELL -> true;
            case NONE -> dragSelects;
            default -> false;
        };
    }

    private PlayerCamera camera() {
        PlayerCameraState cameraState = state(PlayerCameraState.class);
        return cameraState != null && cameraState.isCameraInputAllowed() ? cameraState.getCamera() : null;
    }

    /** Keeps the ground under the finger while it moves. */
    @Override
    public void pan(float fromX, float fromY, float toX, float toY) {
        PlayerCamera camera = camera();
        if (camera == null) {
            return;
        }
        Vector3f lookAt = camera.getLookAt();
        Vector3f from = ground(fromX, fromY, lookAt.y);
        Vector3f to = ground(toX, toY, lookAt.y);
        if (from == null || to == null) {
            return;
        }
        Vector3f delta = from.subtractLocal(to);

        // Near the horizon a pixel is many tiles
        float most = 4 * WorldUtils.TILE_WIDTH;
        if (delta.length() > most) {
            delta.normalizeLocal().multLocal(most);
        }
        lookAt.addLocal(delta);
        Vector2f limit = camera.getLimit();
        lookAt.x = FastMath.clamp(lookAt.x, 0, limit.x * WorldUtils.TILE_WIDTH);
        lookAt.z = FastMath.clamp(lookAt.z, 0, limit.y * WorldUtils.TILE_WIDTH);
        camera.setLookAt(lookAt);
    }

    private Vector3f ground(float x, float y, float height) {
        Camera cam = app.getCamera();
        Vector2f screen = new Vector2f(x, y);
        Vector3f origin = cam.getWorldCoordinates(screen, 0f);
        Vector3f direction = cam.getWorldCoordinates(screen, 1f).subtractLocal(origin).normalizeLocal();
        if (direction.y > -0.05f) {
            return null;
        }
        return direction.multLocal((height - origin.y) / direction.y).addLocal(origin);
    }

    @Override
    public void zoom(float factor) {
        PlayerCamera camera = camera();
        if (camera == null) {
            zoomLeft = 0;
            return;
        }
        zoomLeft += FastMath.log(factor);
        while (Math.abs(zoomLeft) >= ZOOM_STEP) {
            float direction = Math.signum(zoomLeft);
            camera.zoom(direction);
            zoomLeft -= direction * ZOOM_STEP;
        }
    }

    @Override
    public void scroll(float right, float up) {
        PlayerCamera camera = camera();
        if (camera != null) {
            // As fast as the game's own scroll keys, and its option for that
            float speed = SCROLL_SPEED * Main.getUserSettings().getFloat(Settings.Setting.SCROLL_SPEED);
            camera.move(-right * speed, 0);
            camera.move(0, up * speed);
        }
    }

    @Override
    public void goToHeart() {
        PlayerState player = state(PlayerState.class);
        if (player != null && camera() != null) {
            player.zoomToDungeon();
        }
    }

    @Override
    public void rotate(float radians) {
        PlayerCamera camera = camera();
        if (camera != null) {
            // The dungeon turns with the fingers, so the camera goes the other way
            camera.rotateAround(-radians);
        }
    }
}
