package okandroid.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Asks GitHub for a newer build of this app, and for changes in OpenKeeper's
 * source that no build has yet.
 *
 * @param build the newest build's number, which Android goes by
 * @param version what it is called, like 0.8.0
 * @param download where its APK is, null if there is none
 * @param pending the titles of OpenKeeper's changes that are not in the newest build, newest first
 * @param more whether there are even more than those
 */
record Updates(int build, String version, String download, List<String> pending, boolean more) {

    private static final String API = "https://api.github.com/repos/";
    private static final String OPENKEEPER = "tonihele/OpenKeeper";
    private static final int PAGE = 50;
    private static final int LIMIT = 4 * 1024 * 1024;
    private static final Pattern SOURCE = Pattern.compile("OpenKeeper source: ([0-9a-f]{40})");

    /**
     * @param repository this app's repository, as owner/name
     * @param source the OpenKeeper commit that the running app is made from
     */
    static Updates check(String repository, String source) throws IOException, JSONException {
        String release = get(API + repository + "/releases/latest");
        return parse(repository, source, release, get(API + OPENKEEPER + "/commits?per_page=" + PAGE));
    }

    static Updates parse(String repository, String source, String releaseJson, String commitsJson) throws JSONException {
        JSONObject release = new JSONObject(releaseJson);
        String tag = release.getString("tag_name");
        int build = tag.matches("build-\\d{1,9}") ? Integer.parseInt(tag.substring(6)) : 0;
        String name = release.optString("name");
        String version = name.matches("\\d{1,5}(\\.\\d{1,5}){1,3}") ? name : "build " + build;
        String download = null;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            String url = assets.getJSONObject(i).getString("browser_download_url");
            if (url.startsWith("https://github.com/" + repository + "/releases/download/") && url.endsWith(".apk")) {
                download = url;
            }
        }
        Matcher made = SOURCE.matcher(release.optString("body"));
        String newest = made.find() ? made.group(1) : source;

        List<String> pending = new ArrayList<>();
        JSONArray commits = new JSONArray(commitsJson);
        boolean found = false;
        for (int i = 0; i < commits.length() && !found; i++) {
            JSONObject commit = commits.getJSONObject(i);
            found = commit.getString("sha").equals(newest);
            if (!found) {
                String title = commit.getJSONObject("commit").getString("message").split("\n", 2)[0];
                pending.add(title.replaceAll("\\s*\\(#\\d+\\)$", ""));
            }
        }
        return new Updates(build, version, download, List.copyOf(pending), !found);
    }

    private static String get(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "openkeeper-android");
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub answered " + code + " for " + url);
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0;) {
                    out.write(buffer, 0, n);
                    if (out.size() > LIMIT) {
                        throw new IOException("Too long an answer from " + url);
                    }
                }
                return out.toString(StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
