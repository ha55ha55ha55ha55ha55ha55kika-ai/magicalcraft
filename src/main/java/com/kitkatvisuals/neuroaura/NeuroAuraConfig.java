package com.kitkatvisuals.neuroaura;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Settings edited from the in-game screen. Stored in config/kitkatvisuals/neuroaura.properties. */
public final class NeuroAuraConfig {
    public static final double REACH_MIN = 1.0, REACH_MAX = 3.0;
    public static final double FOV_MIN = 30.0, FOV_MAX = 360.0;
    public static final int MIN_HITS_MIN = 50, MIN_HITS_MAX = 1000;
    public static final double RANGE_MIN = 3.0, RANGE_MAX = 12.0;
    public static final double SPEED_MIN = 1.0, SPEED_MAX = 20.0;

    public static double reach = 3.0;
    public static double fov = 100.0;
    public static int minHits = 200;
    public static double aimRange = 8.0;   // how far away targets are tracked (attack still needs `reach`)
    public static double aimSpeed = 6.0;   // higher = faster, lower = smoother
    public static boolean weaponOnly = true;

    private static Path file;

    private NeuroAuraConfig() {}

    public static void load(Path path) {
        file = path;
        if (!Files.isRegularFile(path)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            p.load(in);
            reach = clamp(Double.parseDouble(p.getProperty("reach", "3.0")), REACH_MIN, REACH_MAX);
            fov = clamp(Double.parseDouble(p.getProperty("fov", "100.0")), FOV_MIN, FOV_MAX);
            aimRange = clamp(Double.parseDouble(p.getProperty("aimRange", "8.0")), RANGE_MIN, RANGE_MAX);
            aimSpeed = clamp(Double.parseDouble(p.getProperty("aimSpeed", "6.0")), SPEED_MIN, SPEED_MAX);
            weaponOnly = Boolean.parseBoolean(p.getProperty("weaponOnly", "true"));
            minHits = (int) clamp(Integer.parseInt(p.getProperty("minHits", "200")), MIN_HITS_MIN, MIN_HITS_MAX);
        } catch (IOException | NumberFormatException e) {
            // broken file: keep defaults
        }
    }

    public static void save() {
        if (file == null) return;
        Properties p = new Properties();
        p.setProperty("reach", String.valueOf(reach));
        p.setProperty("fov", String.valueOf(fov));
        p.setProperty("minHits", String.valueOf(minHits));
        p.setProperty("aimRange", String.valueOf(aimRange));
        p.setProperty("aimSpeed", String.valueOf(aimSpeed));
        p.setProperty("weaponOnly", String.valueOf(weaponOnly));
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                p.store(out, "NeuroAura settings");
            }
        } catch (IOException e) {
            // ignore, retried on next close
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
