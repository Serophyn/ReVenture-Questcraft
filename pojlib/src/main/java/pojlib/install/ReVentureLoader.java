package pojlib.install;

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

    private ReVentureLoader() {
    }

    /** The game's classpath: extra libraries, the ReVenture jar, then Minecraft's own libraries. */
    private static String classpath(String launcherDir, String libraries) throws IOException {
        File dir = new File(launcherDir, "reventure");
        File extra = new File(dir, "libs");
        extra.mkdirs();
        File jar = new File(dir, "reventure.jar");
        if (!jar.isFile()) throw new IOException("Put your game jar at " + jar.getAbsolutePath() + " and try again");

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
        return args.toArray(new String[0]);
    }
}
