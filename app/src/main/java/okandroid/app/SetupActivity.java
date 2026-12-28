package okandroid.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.function.IntConsumer;
import okandroid.log.Logger;
import okandroid.log.Logs;

/** The start screen: brings in the game files once, then starts the game. */
public final class SetupActivity extends Activity {

    private static final int PICK_FOLDER = 1;
    private static final int PICK_ZIP = 2;
    private static final int[] HEIGHTS = {600, 720, 900};
    private static final String[] HEIGHT_NAMES = {"Large", "Medium", "Small"};

    private static final String[][] TOUCH = {
        {"Tap", "Pick up, dig, place, press"},
        {"Two-finger tap", "Slap, drop, cancel"},
        {"Drag", "Move the map"},
        {"Hold, then drag", "Mark an area to dig"},
        {"Pinch", "Zoom"},
        {"Twist", "Turn the view"},
        {"Swipe back", "Game menu, skip a movie"}};
    private static final String[][] CONTROLLER = {
        {"In the dungeon"},
        {"Left stick", "Move the map"},
        {"Right stick", "Move the hand"},
        {"A", "Pick up, dig, place. Hold it to mark an area"},
        {"B", "Slap, drop, cancel"},
        {"X", "Go to your dungeon heart"},
        {"Y", "Full map"},
        {"LB, RB", "Turn the view"},
        {"LT, RT", "Zoom out, in"},
        {"D-pad", "Move the hand slowly"},
        {"Left stick click", "Go to the next fight"},
        {"Right stick click", "Center the hand"},
        {"Start", "Game menu"},
        {"Inside a creature"},
        {"Left stick", "Walk"},
        {"Right stick", "Look around"},
        {"RT or A", "Attack"},
        {"LT", "Run"},
        {"LB, RB or D-pad", "Choose the attack"},
        {"B", "Leave"}};

    /** Survives the activity being recreated, e.g. when the phone folds */
    private static volatile boolean working;
    private static volatile String message = "";
    private static volatile int percent = -1;
    private static volatile SetupActivity current;

    private static final long CHECK_AGAIN = 30 * 60 * 1000;
    private static volatile Updates updates;
    private static volatile long checkedAt = -CHECK_AGAIN;
    private static volatile boolean checking;
    private static volatile boolean checkFailed;

    private SharedPreferences settings;
    private TextView status;
    private LavaBar bar;
    private LinearLayout column;
    private LinearLayout files;
    private Button play;
    private Button folder;
    private Button zip;
    private CheckBox movies;
    private Button update;
    private Button check;
    private TextView version;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = this;
        settings = getSharedPreferences("app", MODE_PRIVATE);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setBackground(new DungeonWall(getResources().getDisplayMetrics().density));
        page.setClipChildren(false); // The torches light up more than their own place
        page.addView(new TorchView(this), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(188)));

        column = new LinearLayout(this) {
            @Override
            protected void onMeasure(int width, int height) {
                // Lines get too long to read on the unfolded or turned phone
                super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(dp(520), MeasureSpec.getSize(width)), MeasureSpec.EXACTLY), height);
            }
        };
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(20), 0, dp(20), dp(28));
        page.addView(column);

        status = text("", 19, Look.PARCHMENT);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        status.setShadowLayer(dp(3), 0, dp(1), 0xFF000000);
        column.addView(status, below(0));
        bar = new LavaBar(this);
        LinearLayout.LayoutParams barPlace = below(8);
        barPlace.height = dp(18);
        column.addView(bar, barPlace);
        play = button("Play", StoneDrawable.Kind.EMBER, v -> play());
        play.setTextSize(30);
        play.setMinHeight(dp(72));
        column.addView(play, below(12));
        update = button("", StoneDrawable.Kind.STONE, v -> download());
        update.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_enabled}, {}}, new int[]{Look.FLAME, 0x80BCA988}));
        column.addView(update, below(10));

        files = section("Game files");
        folder = button("Choose game folder", StoneDrawable.Kind.STONE, v -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER));
        files.addView(folder, below(8));
        zip = button("Choose zip file", StoneDrawable.Kind.STONE, v -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_ZIP));
        files.addView(zip, below(8));
        column.addView(files, below(18));

        LinearLayout options = section("Options");
        movies = new CheckBox(this);
        movies.setText("Play the intro movies");
        movies.setTypeface(Look.body(this));
        movies.setTextSize(18);
        movies.setTextColor(Look.PARCHMENT);
        movies.setButtonTintList(ColorStateList.valueOf(Look.GOLD));
        movies.setMinHeight(dp(48));
        movies.setChecked(settings.getBoolean("movies", true));
        movies.setOnCheckedChangeListener((v, on) -> settings.edit().putBoolean("movies", on).apply());
        options.addView(movies, below(4));
        options.addView(text("Hold the phone", 18, Look.PARCHMENT), below(8));
        options.addView(choice(new String[]{"Sideways", "Upright"}, settings.getBoolean("portrait", false) ? 1 : 0,
                i -> settings.edit().putBoolean("portrait", i == 1).apply()), below(6));
        options.addView(text("Size of the game's buttons and text", 18, Look.PARCHMENT), below(8));
        int height = settings.getInt("height", 720);
        int size = HEIGHTS.length - 1;
        while (size > 0 && HEIGHTS[size] != height) {
            size--;
        }
        options.addView(choice(HEIGHT_NAMES, size, i -> settings.edit().putInt("height", HEIGHTS[i]).apply()), below(6));
        column.addView(options, below(18));

        LinearLayout controls = section("Controls");
        fold(controls, "Touch", TOUCH);
        fold(controls, "Controller", CONTROLLER);
        column.addView(controls, below(18));

        LinearLayout about = section("Updates and help");
        version = text("", 17, Look.PARCHMENT_DIM);
        about.addView(version, below(4));
        check = button("Check for updates", StoneDrawable.Kind.STONE, v -> checkForUpdates());
        about.addView(check, below(10));
        about.addView(button("Share log files", StoneDrawable.Kind.STONE, v -> shareLogs()), below(8));
        column.addView(about, below(18));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER); // A stone wall does not stretch
        scroll.addView(page);
        // Keeps the clock readable when text scrolls underneath
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xF014100E, 0xC014100E, 0x0014100E}));
        FrameLayout all = new FrameLayout(this);
        all.addView(scroll);
        all.addView(shade, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0));
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            page.setPadding(i.left, i.top, i.right, i.bottom); // The wall goes on behind the bars
            shade.getLayoutParams().height = i.top * 5 / 4;
            shade.requestLayout();
            return insets;
        });
        setContentView(all);
        if (!working) {
            message = "";
        }
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SystemClock.elapsedRealtime() - checkedAt > CHECK_AGAIN) {
            checkForUpdates();
        }
    }

    private void checkForUpdates() {
        if (checking) {
            return;
        }
        checking = true;
        checkFailed = false;
        refresh();
        String repository = about("repository");
        String source = about("source");
        new Thread(() -> {
            try {
                updates = Updates.check(repository, source);
                checkedAt = SystemClock.elapsedRealtime();
            } catch (Exception e) { // Playing works without a connection, too
                Logs.write(Logger.Level.INFO, "Setup", "Could not check for updates: " + e, null);
                checkFailed = true;
            }
            checking = false;
            refreshCurrent();
        }, "Updates").start();
    }

    /** What the build put into the manifest */
    private String about(String name) {
        try {
            String value = getPackageManager().getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA)
                    .metaData.getString("openkeeper." + name, "");
            return value.substring(value.indexOf(':') + 1);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private int build() {
        try {
            return (int) getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The browser downloads it, and Android asks whether to install it */
    private void download() {
        Updates found = updates;
        if (found != null && found.download() != null) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(found.download())));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "There is no browser to download it with", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void refreshUpdates() {
        Updates found = updates;
        boolean newer = found != null && found.download() != null && found.build() > build();
        update.setVisibility(newer ? View.VISIBLE : View.GONE);
        update.setText(newer ? "Update to " + found.version() : "");
        update.setEnabled(!working);
        check.setEnabled(!checking);

        StringBuilder text = new StringBuilder("This is version " + version() + ", made from OpenKeeper "
                + about("source").substring(0, 7) + ".\n");
        if (checking) {
            text.append("Checking for updates...");
        } else if (checkFailed) {
            text.append("Could not check for updates. Is the phone online?");
        } else if (found != null) {
            int count = found.pending().size();
            if (newer) {
                text.append("Version ").append(found.version()).append(" is out.");
            } else if (count == 0) {
                text.append("It is up to date with OpenKeeper.");
            } else {
                text.append("It is the newest version.");
            }
            if (count > 0) {
                text.append("\n\nOpenKeeper has ").append(count).append(found.more() ? " or more" : "")
                        .append(count == 1 && !found.more() ? " change" : " changes")
                        .append(" that no version has yet. GitHub tries them once a day, and an update shows up here if they work:");
                for (String title : found.pending().subList(0, Math.min(count, 8))) {
                    text.append("\n\u2022 ").append(title);
                }
            }
        }
        version.setText(text);
    }

    @Override
    protected void onDestroy() {
        if (current == this) {
            current = null;
        }
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams below(int space) {
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        place.topMargin = dp(space);
        return place;
    }

    private StoneDrawable stone(StoneDrawable.Kind kind) {
        return new StoneDrawable(kind, getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int size, int color) {
        TextView view = new TextView(this);
        view.setText(s);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Look.body(this));
        view.setLineSpacing(0, 0.84f);
        view.setFontFeatureSettings("lnum");
        return view;
    }

    private Button button(String s, StoneDrawable.Kind kind, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(s);
        button.setAllCaps(false);
        button.setTypeface(Look.title(this));
        button.setTextSize(21);
        button.setLineSpacing(0, 0.84f);
        button.setFontFeatureSettings("lnum");
        button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_enabled}, {}},
                new int[]{kind == StoneDrawable.Kind.EMBER ? 0xFFFFE7B0 : Look.PARCHMENT, 0x80BCA988}));
        button.setShadowLayer(dp(2), 0, dp(1), 0xC0000000);
        button.setBackground(stone(kind));
        button.setStateListAnimator(null);
        button.setMinHeight(dp(54));
        button.setPadding(dp(16), dp(8), dp(16), dp(8));
        button.setOnClickListener(action);
        return button;
    }

    private RadioGroup choice(String[] names, int chosen, IntConsumer action) {
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < names.length; i++) {
            RadioButton button = new RadioButton(this);
            button.setId(View.generateViewId());
            button.setText(names[i]);
            button.setButtonDrawable(null);
            button.setGravity(Gravity.CENTER);
            button.setTypeface(Look.title(this));
            button.setTextSize(19);
            button.setMinHeight(dp(48));
            button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Look.ROCK, Look.PARCHMENT}));
            button.setBackground(stone(StoneDrawable.Kind.STONE));
            RadioGroup.LayoutParams place = new RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.WRAP_CONTENT, 1);
            place.leftMargin = i == 0 ? 0 : dp(8);
            group.addView(button, place);
            if (i == chosen) {
                group.check(button.getId());
            }
            int index = i;
            button.setOnClickListener(v -> action.accept(index));
        }
        return group;
    }

    private LinearLayout section(String name) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(stone(StoneDrawable.Kind.PANEL));
        panel.setPadding(dp(16), dp(10), dp(16), dp(16));
        TextView heading = text(name, 24, Look.GOLD);
        heading.setTypeface(Look.title(this));
        heading.setAccessibilityHeading(true);
        panel.addView(heading);
        return panel;
    }

    /** A list that opens with a tap: pairs of what to do and what it does, or a heading alone. */
    private void fold(LinearLayout panel, String name, String[][] rows) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(4), dp(4), dp(4), dp(6));
        for (String[] row : rows) {
            if (row.length == 1) {
                TextView heading = text(row[0], 17, Look.FLAME);
                heading.setTypeface(Look.bold(this));
                list.addView(heading, below(8));
                continue;
            }
            LinearLayout line = new LinearLayout(this);
            TextView what = text(row[0], 17, Look.GOLD);
            what.setTypeface(Look.bold(this));
            line.addView(what, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2));
            line.addView(text(row[1], 17, Look.PARCHMENT), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3));
            list.addView(line, below(6));
        }
        list.setVisibility(View.GONE);
        Button header = button(name, StoneDrawable.Kind.STONE, null);
        header.setStateDescription("Closed");
        header.setOnClickListener(v -> {
            boolean open = list.getVisibility() != View.VISIBLE;
            list.setVisibility(open ? View.VISIBLE : View.GONE);
            header.setActivated(open);
            header.setTextColor(open ? Look.ROCK : Look.PARCHMENT);
            header.setShadowLayer(open ? 0 : dp(2), 0, dp(1), 0xC0000000);
            header.setStateDescription(open ? "Open" : "Closed");
        });
        panel.addView(header, below(8));
        panel.addView(list);
    }

    private void pick(Intent intent, int request) {
        startActivityForResult(intent, request);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result == RESULT_OK && data != null && data.getData() != null) {
            work(request, data.getData());
        }
    }

    /** @param source null to only finish the conversion */
    private void work(int request, Uri source) {
        if (working) {
            return;
        }
        working = true;
        message = "Starting";
        percent = -1;
        refresh();
        View view = new View(getApplicationContext());
        new Thread(null, () -> {
            try {
                GameFiles.Progress progress = (text, p) -> {
                    message = text;
                    percent = p;
                    refreshCurrent();
                };
                if (source != null) {
                    File game = request == PICK_ZIP ? GameFiles.importZip(getContentResolver(), source, progress)
                            : GameFiles.importFolder(getContentResolver(), source, progress);
                    Converter.setGameFolder(game);
                }
                Converter.convert(getApplicationContext(), view, progress);
                message = "";
            } catch (Throwable e) {
                Logs.write(Logger.Level.ERROR, "Setup", "Setup failed", e);
                message = e instanceof OutOfMemoryError ? "The phone ran out of memory. Try once more, finished parts are kept."
                        : e.getMessage() == null ? e.toString() : e.getMessage();
            }
            working = false;
            refreshCurrent();
        }, "Setup", 8L * 1024 * 1024).start();
    }

    private static void refreshCurrent() {
        SetupActivity activity = current;
        if (activity != null) {
            activity.runOnUiThread(activity::refresh);
        }
    }

    private void refresh() {
        boolean ready = !working && Converter.isReady();
        boolean imported = AppDirs.gameFiles().isDirectory();
        if (working) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            status.setText(message + (percent >= 0 ? " (" + percent + "%)" : "") + "\nThis takes several minutes. Keep the app open.");
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            String what = ready ? "Ready to play."
                    : imported ? "The game files are here, but still need converting."
                    : "Copy your Dungeon Keeper 2 folder from your PC to the phone, then choose it here.";
            status.setText(message.isEmpty() ? what : message);
        }
        bar.setVisibility(working ? View.VISIBLE : View.GONE);
        bar.setPercent(percent);
        play.setVisibility(ready || imported ? View.VISIBLE : View.GONE);
        play.setEnabled(!working && (ready || imported));
        // Getting the files comes first, but is rarely needed again
        int place = ready ? column.getChildCount() - 1 : column.indexOfChild(update) + 1;
        if (column.indexOfChild(files) != place) {
            column.removeView(files);
            column.addView(files, place);
        }
        play.setText(ready || !imported ? "Play" : "Finish converting");
        folder.setEnabled(!working);
        folder.setText(imported ? "Choose another folder" : "Choose game folder");
        zip.setEnabled(!working);
        refreshUpdates();
    }

    private void play() {
        if (!Converter.isReady()) {
            work(0, null);
            return;
        }
        boolean portrait = settings.getBoolean("portrait", false);
        startActivity(new Intent(this, portrait ? UprightActivity.class : GameActivity.class)
                .putExtra("movies", movies.isChecked())
                .putExtra("portrait", portrait)
                .putExtra("height", settings.getInt("height", 720)));
    }

    private void shareLogs() {
        ArrayList<Uri> uris = new ArrayList<>();
        for (String name : LogProvider.FILES) {
            if (new File(getFilesDir(), name).exists()) {
                uris.add(LogProvider.uri(name));
            }
        }
        Intent send = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/plain")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!uris.isEmpty()) {
            ClipData clip = ClipData.newRawUri("logs", uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            send.setClipData(clip);
            startActivity(Intent.createChooser(send, "Share log files"));
        }
    }
}
