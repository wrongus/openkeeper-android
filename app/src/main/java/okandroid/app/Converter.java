package okandroid.app;

import android.content.Context;
import android.view.View;
import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.system.JmeSystem;
import com.jme3.system.android.JmeAndroidSystem;
import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import okandroid.log.Logger;
import okandroid.log.Logs;
import toniarts.openkeeper.Main;
import toniarts.openkeeper.tools.convert.AssetsConverter;
import toniarts.openkeeper.utils.SettingUtils;

/** Runs OpenKeeper's own conversion of the original files into its formats. */
final class Converter {

    private static final String FOLDER_KEY = "DungeonKeeperIIFolder";

    private Converter() {
    }

    /** Points OpenKeeper to the game files. Must come before other game classes, some look up the folder once. */
    static void setGameFolder(File game) {
        SettingUtils.getInstance().getSettings().putString(FOLDER_KEY, game.getAbsolutePath() + File.separator);

        // New files, so everything is converted anew
        for (AssetsConverter.ConvertProcess process : AssetsConverter.ConvertProcess.values()) {
            SettingUtils.getInstance().getSettings().putInteger(process.getSettingName(), 0);
        }
        SettingUtils.getInstance().saveSettings();
    }

    static boolean isReady() {
        String folder = SettingUtils.getInstance().getSettings().getString(FOLDER_KEY);

        // The order matters: AssetsConverter must not load before the folder is known
        return folder != null && new File(folder).isDirectory()
                && !AssetsConverter.isConversionNeeded(Main.getApplicationSettings());
    }

    static void convert(Context context, View view, GameFiles.Progress progress) throws IOException {
        JmeAndroidSystem.setView(view); // Its context leads to the app's own files
        new File(AssetsConverter.getAssetsFolder()).mkdirs();
        AssetManager assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assets.registerLocator(AssetsConverter.getAssetsFolder(), FileLocator.class);

        Map<AssetsConverter.ConvertProcess, Integer> percents = new EnumMap<>(AssetsConverter.ConvertProcess.class);
        Exception[] failure = new Exception[1];
        String folder = SettingUtils.getInstance().getSettings().getString(FOLDER_KEY);
        AssetsConverter converter = new AssetsConverter(folder, assets) {
            @Override
            public void onUpdateStatus(Integer current, Integer total, ConvertProcess process) {
                if (current != null && total != null && total > 0) {
                    report(process, current * 100 / total);
                }
            }

            @Override
            public void onComplete(ConvertProcess process) {
                // Finished parts are kept if a later one fails
                synchronized (percents) {
                    SettingUtils.getInstance().saveSettings();
                }
                report(process, 100);
            }

            @Override
            public void onError(Exception ex, ConvertProcess process) {
                Logs.write(Logger.Level.ERROR, "Converter", "Failed at " + process, ex);
                synchronized (percents) {
                    failure[0] = ex;
                }
            }

            private void report(ConvertProcess process, int percent) {
                int sum = 0;
                synchronized (percents) {
                    percents.put(process, percent);
                    for (ConvertProcess p : percents.keySet()) {
                        sum += percents.get(p);
                    }
                }
                progress.update("Converting " + process.toString().toLowerCase(java.util.Locale.ROOT),
                        Math.min(99, sum / ConvertProcess.values().length));
            }
        };
        boolean ok = converter.convertAssets();
        SettingUtils.getInstance().saveSettings();
        if (!ok || failure[0] != null) {
            throw new IOException("Converting the game failed" + (failure[0] == null ? "" : ": " + failure[0].getMessage()), failure[0]);
        }
    }
}
