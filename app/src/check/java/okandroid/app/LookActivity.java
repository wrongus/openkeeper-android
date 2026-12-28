package okandroid.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import java.util.List;
import okandroid.input.GestureMouseInput;
import okandroid.input.TouchGestures;
import toniarts.openkeeper.view.Portrait;
import toniarts.openkeeper.view.TouchBridge;

/** Shows the app's own screens in states that need game files or an update, for tools/check.sh to take pictures of. */
public final class LookActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String show = getIntent().getStringExtra("show");
        try {
            if ("working".equals(show) || "update".equals(show)) {
                boolean working = "working".equals(show);
                set(SetupActivity.class, null, "working", working);
                set(SetupActivity.class, null, "message", working ? "Converting textures" : "");
                set(SetupActivity.class, null, "percent", working ? 42 : -1);
                set(SetupActivity.class, null, "checkedAt", android.os.SystemClock.elapsedRealtime());
                set(SetupActivity.class, null, "updates", new Updates(999, "0.9.0", "https://example.com",
                        List.of("Creatures take their pay on time", "Doors close behind imps"), false));
                startActivity(new Intent(this, SetupActivity.class));
                finish();
                int scroll = getIntent().getIntExtra("scroll", 0);
                if (scroll > 0) {
                    new android.os.Handler(getMainLooper()).postDelayed(() -> scroll(scroll), 3000);
                }
                return;
            }
            boolean portrait = getIntent().getBooleanExtra("portrait", false);
            Portrait.set(portrait);
            setRequestedOrientation(portrait ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            TouchBridge bridge = new TouchBridge();
            set(TouchBridge.class, bridge, "lastMode", "map".equals(show) ? TouchGestures.Mode.MAP : TouchGestures.Mode.POSSESSION);
            set(TouchBridge.class, bridge, "toolActive", true);
            set(TouchBridge.class, bridge, "levelEnded", "map".equals(show));
            FrameLayout all = new FrameLayout(this);
            all.setBackground(new DungeonWall(getResources().getDisplayMetrics().density));
            all.addView(new ControlsView(this, new GestureMouseInput(bridge, bridge, 10, () -> { }), bridge, 720));
            setContentView(all);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Opens the lists and scrolls down, in percent of the screen's height */
    private static void scroll(int percent) {
        try {
            Field field = SetupActivity.class.getDeclaredField("current");
            field.setAccessible(true);
            Activity activity = (Activity) field.get(null);
            java.util.ArrayList<android.view.View> found = new java.util.ArrayList<>();
            android.view.View root = activity.getWindow().getDecorView();
            root.findViewsWithText(found, "Controller", android.view.View.FIND_VIEWS_WITH_TEXT);
            found.get(0).performClick();
            android.view.ViewGroup content = activity.findViewById(android.R.id.content);
            android.view.View page = ((android.view.ViewGroup) content.getChildAt(0)).getChildAt(0);
            page.post(() -> page.scrollTo(0, root.getHeight() * percent / 100));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set(Class<?> type, Object object, String name, Object value) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }
}
