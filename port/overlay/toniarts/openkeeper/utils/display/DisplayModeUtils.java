package toniarts.openkeeper.utils.display;

import java.util.List;
import toniarts.openkeeper.Main;

/** A phone has one display mode: its screen, at the size picked in the app's start screen. */
public final class DisplayModeUtils implements DisplayModeProvider {

    private static final DisplayModeUtils INSTANCE = new DisplayModeUtils();

    public static DisplayModeUtils getInstance() {
        return INSTANCE;
    }

    private DisplayModeUtils() {
    }

    @Override
    public List<DisplayMode> getDisplayModes() {
        return List.of(new DisplayMode(Main.getUserSettings().getAppSettings()));
    }

    @Override
    public boolean isFullScreenSupported() {
        return false;
    }

    @Override
    public boolean isBorderlessFullScreenSupported() {
        return false;
    }
}
