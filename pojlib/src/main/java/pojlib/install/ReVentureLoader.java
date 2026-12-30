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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import pojlib.LauncherApi;
import pojlib.util.Logger;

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

    /**
     * Gets the client jar from the latest release when there is none, or when the release's is not the one on the
     * headset. This runs at every start of the game. Offline, or if anything goes wrong, the jar there is stays. A
     * file named "no-update" next to the jar keeps it as it is. The replaced jar is kept as reventure.jar.old.
     */
    private static void update(File jar) throws IOException {
        File dir = jar.getParentFile();
        if (jar.isFile() && new File(dir, "no-update").exists()) return;
        try {
            if (jar.isFile()) LauncherApi.setTask("Checking for a newer ReVenture");
            JSONObject asset = latestClient();
            // changes when the release's jar does, also when it is uploaded again under the same name
            String version = asset.getLong("id") + " " + asset.getString("updated_at");
            long size = asset.getLong("size");
            File stamp = new File(dir, jar.getName() + ".version");
            if (jar.isFile()) {
                if (stamp.isFile() && version.equals(new String(Files.readAllBytes(stamp.toPath()), StandardCharsets.UTF_8))) return;
                // a jar from before versions were noted: the same size is the same jar
                if (!stamp.isFile() && jar.length() == size) {
                    Files.write(stamp.toPath(), version.getBytes(StandardCharsets.UTF_8));
                    return;
                }
            }

            // only a complete download gets the real name
            dir.mkdirs();
            File part = new File(jar.getPath() + ".part");
            Logger.getInstance().appendToLog("Downloading " + asset.getString("name"));
            try (InputStream in = open(asset.getString("browser_download_url")).getInputStream();
                 OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[65536];
                long done = 0;
                int shown = -1;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    done += n;
                    int percent = (int) (done * 100 / Math.max(1, size));
                    if (percent != shown) {
                        shown = percent;
                        LauncherApi.setTask("Downloading ReVenture " + percent + "%");
                    }
                }
            }
            if (part.length() != size) throw new IOException("The download stopped early.");
            if (jar.isFile()) Files.move(jar.toPath(), new File(jar.getPath() + ".old").toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (!part.renameTo(jar)) throw new IOException("Could not save the jar.");
            Files.write(stamp.toPath(), version.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            if (jar.isFile()) {
                Logger.getInstance().appendToLog("No ReVenture update, starting the one here: " + e.getMessage());
                return;
            }
            throw new IOException("Downloading ReVenture failed: " + e.getMessage() + " Or put your game jar at "
                    + jar.getAbsolutePath() + " yourself.", e);
        }
    }

    /** The latest release's client jar, as GitHub describes it. */
    private static JSONObject latestClient() throws IOException, JSONException {
        HttpURLConnection api = open("https://api.github.com/repos/" + RELEASES + "/releases/latest");
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (InputStream in = api.getInputStream()) {
            copy(in, text);
        }
        JSONArray assets = new JSONObject(text.toString("UTF-8")).getJSONArray("assets");
        // the client is the jar named just "ReVenture 1.3.jar"; GitHub turns the space into a dot
        JSONObject client = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (asset.getString("name").toLowerCase(Locale.ROOT).matches("reventure[ ._-]?\\d+(\\.\\d+)*\\.jar")) {
                client = asset;
            }
        }
        if (client == null) throw new IOException("The latest release has no client jar.");
        return client;
    }

    private static HttpURLConnection open(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestProperty("User-Agent", "ReVenture-Questcraft");
        connection.setConnectTimeout(8000);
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
        update(jar);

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
