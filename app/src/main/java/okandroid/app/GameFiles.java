package okandroid.app;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Copies the player's own Dungeon Keeper 2 files into the app. */
final class GameFiles {

    interface Progress {

        /** @param percent -1 if unknown */
        void update(String message, int percent);
    }

    private static final String[] SKIP = {".exe", ".dll", ".pdf", ".ico", ".lnk", ".msi", ".cab"};
    private static final String[] TEST_FILE = {"data", "editor", "maps", "frontend3dlevel.kwd"};

    private GameFiles() {
    }

    private static boolean wanted(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String end : SKIP) {
            if (lower.endsWith(end)) {
                return false;
            }
        }
        return true;
    }

    private record Source(Uri uri, String path, long size) {
    }

    /** @return the game's folder inside the app */
    static File importFolder(ContentResolver resolver, Uri tree, Progress progress) throws IOException {
        progress.update("Looking through the folder", -1);
        List<Source> files = new ArrayList<>();
        long total = 0;
        ArrayDeque<String[]> folders = new ArrayDeque<>();
        folders.add(new String[]{DocumentsContract.getTreeDocumentId(tree), ""});
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        while (!folders.isEmpty()) {
            String[] folder = folders.poll();
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder[0]);
            try (Cursor c = resolver.query(children, columns, null, null, null)) {
                while (c != null && c.moveToNext()) {
                    String path = folder[1] + c.getString(1);
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                        folders.add(new String[]{c.getString(0), path + "/"});
                    } else if (wanted(path)) {
                        files.add(new Source(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)), path, c.getLong(3)));
                        total += c.getLong(3);
                    }
                }
            }
            if (files.size() > 20000) {
                throw new IOException("That folder has too many files. Pick the Dungeon Keeper 2 folder itself.");
            }
        }
        if (files.stream().noneMatch(f -> f.path.toLowerCase(Locale.ROOT).endsWith(String.join("/", TEST_FILE)))) {
            throw new IOException("Dungeon Keeper 2 isn't in that folder. Pick the folder that has \"Data\" in it.");
        }
        File staging = startStaging(total);
        long copied = 0;
        for (Source file : files) {
            try (InputStream in = resolver.openInputStream(file.uri)) {
                save(staging, file.path, in);
            }
            copied += file.size;
            progress.update("Copying the game", total == 0 ? -1 : (int) (copied * 100 / total));
        }
        return finish(staging);
    }

    static File importZip(ContentResolver resolver, Uri zip, Progress progress) throws IOException {
        File staging = startStaging(0);
        int count = 0;
        try (InputStream raw = resolver.openInputStream(zip); ZipInputStream in = new ZipInputStream(raw)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (!entry.isDirectory() && wanted(entry.getName())) {
                    save(staging, entry.getName().replace('\\', '/'), in);
                    progress.update("Unpacking, " + ++count + " files", -1);
                }
            }
        }
        return finish(staging);
    }

    private static File startStaging(long needed) throws IOException {
        File staging = new File(AppDirs.home(), "dk2-new");
        delete(staging);

        // The converted copy takes about as much again
        if (needed > 0 && new File(AppDirs.home()).getUsableSpace() < needed * 2 + 200_000_000L) {
            throw new IOException("Not enough free space. About " + (needed * 2 + 200_000_000L) / 1_000_000 + " MB is needed.");
        }
        Files.createDirectories(staging.toPath());
        return staging;
    }

    private static void save(File root, String path, InputStream in) throws IOException {
        Path target = root.toPath().resolve(path).normalize();
        if (!target.startsWith(root.toPath())) {
            throw new IOException("Unsafe file name " + path);
        }
        Files.createDirectories(target.getParent());
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static File finish(File staging) throws IOException {
        if (findGame(staging) == null) {
            delete(staging);
            throw new IOException("Dungeon Keeper 2 isn't in there. It needs the \"Data\" folder with everything in it.");
        }
        File home = AppDirs.gameFiles();
        delete(home);
        if (!staging.renameTo(home)) {
            throw new IOException("Could not store the game files");
        }
        return findGame(home);
    }

    /** Finds the folder that holds "Data", whatever the case of the names. */
    static File findGame(File root) {
        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            File folder = queue.poll();
            File at = folder;
            for (String name : TEST_FILE) {
                at = at == null ? null : child(at, name);
            }
            if (at != null) {
                return folder;
            }
            File[] children = folder.listFiles(File::isDirectory);
            if (children != null) {
                queue.addAll(List.of(children));
            }
        }
        return null;
    }

    private static File child(File folder, String name) {
        File[] files = folder.listFiles((dir, n) -> n.equalsIgnoreCase(name));
        return files == null || files.length == 0 ? null : files[0];
    }

    static void delete(File file) throws IOException {
        if (!file.exists()) {
            return;
        }
        try (Stream<Path> all = Files.walk(file.toPath())) {
            for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }
}
