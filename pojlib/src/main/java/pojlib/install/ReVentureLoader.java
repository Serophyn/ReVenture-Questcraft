package pojlib.install;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * ReVenture, a fork of Minecraft 1.10.2. The game is not downloaded: its client jar is read from
 * {@code <launcher files>/reventure/reventure.jar}, extra libraries from {@code reventure/libs/}. It is started by the
 * legacy launcher, which shows it on a screen in VR.
 */
public final class ReVentureLoader {
    public static final String VERSION = "1.10.2";
    /* The GitHub repository whose latest release holds the client jar, as "owner/name". Must be public */
    private static final String RELEASES = "Serophyn/Minecraft-ReVenture";

    private ReVentureLoader() {
    }

    /** Fetches the client jar from the latest release. Delete the jar on the headset to get a newer one. */
    private static void download(File jar) throws IOException {
        String manual = " Or put your game jar at " + jar.getAbsolutePath() + " yourself.";
        try {
            HttpURLConnection api = open("https://api.github.com/repos/" + RELEASES + "/releases/latest");
            JSONArray assets;
            try (InputStream in = api.getInputStream()) {
                ByteArrayOutputStream text = new ByteArrayOutputStream();
                copy(in, text);
                assets = new JSONObject(text.toString("UTF-8")).getJSONArray("assets");
            }

            // the client is the jar named just "ReVenture 1.3.jar"; GitHub turns the space into a dot
            String url = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                String name = asset.getString("name").toLowerCase(Locale.ROOT);
                if (name.matches("reventure[ ._-]?\\d+(\\.\\d+)*\\.jar")) {
                    url = asset.getString("browser_download_url");
                }
            }
            if (url == null) throw new IOException("The latest release has no client jar.");

            // only a complete download gets the real name
            jar.getParentFile().mkdirs();
            File part = new File(jar.getPath() + ".part");
            try (InputStream in = open(url).getInputStream(); OutputStream out = new FileOutputStream(part)) {
                copy(in, out);
            }
            if (!part.renameTo(jar)) throw new IOException("Could not save the jar.");
        } catch (IOException | JSONException e) {
            throw new IOException("Downloading ReVenture failed: " + e.getMessage() + manual, e);
        }
    }

    private static HttpURLConnection open(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestProperty("User-Agent", "ReVenture-Questcraft");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        return connection;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }

    /** The game's classpath: extra libraries, the ReVenture jar, then Minecraft's own libraries. */
    private static String classpath(String launcherDir, String libraries) throws IOException {
        File dir = new File(launcherDir, "reventure");
        File extra = new File(dir, "libs");
        extra.mkdirs();
        File jar = new File(dir, "reventure.jar");
        if (!jar.isFile()) download(jar);

        List<String> entries = new ArrayList<>();
        File[] jars = extra.listFiles((d, name) -> name.endsWith(".jar"));
        if (jars != null) {
            Arrays.sort(jars);
            for (File file : jars) entries.add(file.getAbsolutePath());
        }
        entries.add(jar.getAbsolutePath());
        entries.add(libraries);
        return String.join(File.pathSeparator, entries);
    }

    public static String[] jvmArgs(VersionInfo minecraft, String launcherDir, String libraries) throws IOException {
        List<String> args = new ArrayList<>(Arrays.asList(
                RisugamiModLoader.jvmArgs(minecraft, classpath(launcherDir, libraries))));
        args.add("-Dquestcraft.legacy.main=net.minecraft.client.main.Main");
        // 1.10.2 needs all of the launcher's arguments, among them --accessToken and --assetIndex
        args.add("-Dquestcraft.legacy.forwardargs=true");
        // ReVenture's own VR, on the headset's OpenXR
        args.add("-Dquestcraft.legacy.gamevr=true");
        return args.toArray(new String[0]);
    }
}
