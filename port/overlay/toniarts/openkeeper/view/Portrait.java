package toniarts.openkeeper.view;

import com.jme3.math.FastMath;
import com.jme3.renderer.Camera;

/** Playing with the phone held upright. It is decided before the game starts, the interface is only built once. */
public final class Portrait {

    /** What the game's camera paths and pictures were made for */
    public static final float OLD_SCREEN = 4f / 3f;

    private static final float WIDEST = 120;

    private static volatile boolean on;

    private Portrait() {
    }

    public static void set(boolean portrait) {
        on = portrait;
    }

    public static boolean isOn() {
        return on;
    }

    /** @param name of an interface file. port.py makes the upright ones from OpenKeeper's */
    public static String layout(String name) {
        return "/Interface/" + name + (on ? "Portrait" : "") + ".xml";
    }

    /**
     * A field of view goes from the top to the bottom, so an upright screen would only show a narrow strip.
     *
     * @param fov in degrees
     * @param width what has to fit next to each other, compared to what the field of view shows from top to bottom
     */
    public static float fov(float fov, float width, Camera camera) {
        return on ? fov(fov, width, camera.getWidth() / (float) camera.getHeight()) : fov;
    }

    static float fov(float fov, float width, float aspect) {
        float half = FastMath.tan(fov * FastMath.DEG_TO_RAD / 2) * width / aspect;
        return Math.max(fov, Math.min(WIDEST, 2 * FastMath.atan(half) * FastMath.RAD_TO_DEG));
    }

    /** How far the shorter side of the screen reaches from its middle, at a distance of one */
    public static float reach(Camera camera) {
        float up = FastMath.tan(camera.getFov() * FastMath.DEG_TO_RAD / 2);
        return on ? up * Math.min(1, camera.getWidth() / (float) camera.getHeight()) : up;
    }
}
