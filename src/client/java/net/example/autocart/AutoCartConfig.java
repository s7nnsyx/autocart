package net.example.autocart;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class AutoCartConfig {
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("zakopt.properties");

    public static boolean enabled = true;
    public static boolean aim = false;
    public static int aimSpeed = 11;
    public static double maxReach = 4.5;
    public static int timeoutTicks = 40;

    public static void load() {
        if (!Files.exists(PATH)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(PATH)) {
            p.load(r);
            enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
            aim = Boolean.parseBoolean(p.getProperty("aim", "false"));
            aimSpeed = (int) clamp(Integer.parseInt(p.getProperty("aimSpeed", "11")), 1, 20);
            maxReach = clamp(Double.parseDouble(p.getProperty("maxReach", "4.5")), 1.0, 10.0);
            timeoutTicks = (int) clamp(Integer.parseInt(p.getProperty("timeoutTicks", "40")), 5, 200);
        } catch (IOException | NumberFormatException ignored) {
            // при ошибке чтения остаются значения по умолчанию
        }
    }

    public static void save() {
        Properties p = new Properties();
        p.setProperty("enabled", Boolean.toString(enabled));
        p.setProperty("aim", Boolean.toString(aim));
        p.setProperty("aimSpeed", Integer.toString(aimSpeed));
        p.setProperty("maxReach", Double.toString(maxReach));
        p.setProperty("timeoutTicks", Integer.toString(timeoutTicks));
        try {
            Files.createDirectories(PATH.getParent());
            try (Writer w = Files.newBufferedWriter(PATH)) {
                p.store(w, "Zakopt settings");
            }
        } catch (IOException ignored) {
            // не удалось сохранить, значения останутся в памяти до перезапуска
        }
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
