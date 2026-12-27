package okandroid.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import okandroid.log.Logger;
import okandroid.log.Logs;

/** The start screen: brings in the game files once, then starts the game. */
public final class SetupActivity extends Activity {

    private static final int PICK_FOLDER = 1;
    private static final int PICK_ZIP = 2;
    private static final int[] HEIGHTS = {600, 720, 900};
    private static final String[] HEIGHT_NAMES = {"Large", "Medium", "Small"};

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
    private ProgressBar bar;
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
        int pad = dp(24);
        page.setPadding(pad, pad, pad, pad);

        TextView title = text("OpenKeeper", 28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        page.addView(title);
        status = text("", 16);
        page.addView(status);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        page.addView(bar);
        play = button("Play", v -> play());
        page.addView(play);
        update = button("", v -> download());
        page.addView(update);
        folder = button("Choose game folder", v -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER));
        page.addView(folder);
        zip = button("Choose zip file", v -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_ZIP));
        page.addView(zip);

        movies = new CheckBox(this);
        movies.setText("Play the intro movies");
        movies.setChecked(settings.getBoolean("movies", true));
        movies.setOnCheckedChangeListener((v, on) -> settings.edit().putBoolean("movies", on).apply());
        page.addView(movies);

        page.addView(text("Size of the game's buttons and text", 16));
        RadioGroup sizes = new RadioGroup(this);
        sizes.setOrientation(LinearLayout.HORIZONTAL);
        int height = settings.getInt("height", 720);
        for (int i = 0; i < HEIGHTS.length; i++) {
            RadioButton size = new RadioButton(this);
            size.setId(View.generateViewId());
            size.setText(HEIGHT_NAMES[i]);
            sizes.addView(size);
            if (HEIGHTS[i] == height) {
                sizes.check(size.getId());
            }
            int value = HEIGHTS[i];
            size.setOnClickListener(v -> settings.edit().putInt("height", value).apply());
        }
        page.addView(sizes);
        page.addView(button("Share log files", v -> shareLogs()));
        check = button("Check for updates", v -> checkForUpdates());
        page.addView(check);
        version = text("", 14);
        page.addView(version);
        page.addView(text("In the dungeon: tap to click, tap with two fingers to right-click, drag to move the map, "
                + "pinch to zoom, twist to turn. Hold, then drag, to mark an area for digging. "
                + "Swipe back for the game menu.", 14));
        page.addView(text("With a controller: left stick moves the map, right stick moves the hand. "
                + "A picks up, digs and places (hold it to mark an area), B slaps, drops and cancels. "
                + "Triggers zoom, LB and RB turn. X goes to your dungeon heart, Y opens the map, "
                + "L3 goes to the next fight, R3 centers the hand. Start opens the game menu.\n"
                + "Inside a creature: left stick walks, LT runs, right stick looks, RT or A attacks, "
                + "LB and RB or the D-pad choose the attack, B leaves.", 14));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
        });
        setContentView(scroll);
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
        update.setText(newer ? "Update to build " + found.build() : "");
        update.setEnabled(!working);
        check.setEnabled(!checking);

        StringBuilder text = new StringBuilder("This is build " + build() + ", made from OpenKeeper "
                + about("source").substring(0, 7) + ".\n");
        if (checking) {
            text.append("Checking for updates...");
        } else if (checkFailed) {
            text.append("Could not check for updates. Is the phone online?");
        } else if (found != null) {
            int count = found.pending().size();
            if (newer) {
                text.append("Build ").append(found.build()).append(" is out.");
            } else if (count == 0) {
                text.append("It is up to date with OpenKeeper.");
            } else {
                text.append("It is the newest build.");
            }
            if (count > 0) {
                text.append("\n\nOpenKeeper has ").append(count).append(found.more() ? " or more" : "")
                        .append(count == 1 && !found.more() ? " change" : " changes")
                        .append(" that no build has yet. GitHub tries them once a day, and an update shows up here if they work:");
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

    private TextView text(String s, int size) {
        TextView view = new TextView(this);
        view.setText(s);
        view.setTextSize(size);
        view.setPadding(0, dp(8), 0, dp(8));
        return view;
    }

    private Button button(String s, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(s);
        button.setAllCaps(false);
        button.setOnClickListener(action);
        return button;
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
        bar.setIndeterminate(percent < 0);
        bar.setProgress(Math.max(0, percent));
        play.setEnabled(!working && (ready || imported));
        play.setText(ready || !imported ? "Play" : "Finish converting");
        folder.setEnabled(!working);
        folder.setText(imported ? "Choose the game folder again" : "Choose game folder");
        zip.setEnabled(!working);
        refreshUpdates();
    }

    private void play() {
        if (!Converter.isReady()) {
            work(0, null);
            return;
        }
        startActivity(new Intent(this, GameActivity.class)
                .putExtra("movies", movies.isChecked())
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
