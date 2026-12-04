package com.kitkatvisuals.neuroaura;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/** Named profiles: one model file per name in config/kitkatvisuals/neuroaura-profiles/. No Minecraft dependencies. */
public final class NeuroAuraProfiles {
    public static final int MAX_NAME = 24;
    private static final String EXT = ".model";
    private static final Set<String> RESERVED = Set.of("con", "prn", "aux", "nul",
        "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
        "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

    private NeuroAuraProfiles() {}

    /** True for text that may appear in the name field while typing (the empty string included). */
    public static boolean allowedText(String s) {
        if (s == null || s.length() > MAX_NAME) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_' || c == '-')) return false;
        }
        return true;
    }

    /** The trimmed name when it is a usable profile name, otherwise null. */
    public static String sanitize(String raw) {
        if (raw == null) return null;
        String name = raw.trim();
        if (name.isEmpty() || !allowedText(name)) return null;
        if (RESERVED.contains(name.toLowerCase(Locale.ROOT))) return null;
        return name;
    }

    public static Path file(Path dir, String name) {
        return dir.resolve(name + EXT);
    }

    /** Profile names found in the folder, sorted ignoring case. Empty when the folder is missing. */
    public static List<String> list(Path dir) {
        List<String> names = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) return names;
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(Files::isRegularFile).forEach(f -> {
                String fn = f.getFileName().toString();
                if (!fn.endsWith(EXT)) return;
                String name = fn.substring(0, fn.length() - EXT.length());
                if (sanitize(name) != null) names.add(name);
            });
        } catch (IOException e) {
            // unreadable folder: show nothing
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    /** The stored spelling of a profile name, matched ignoring case, or null when there is no such profile. */
    public static String find(Path dir, String name) {
        if (name == null) return null;
        for (String n : list(dir)) {
            if (n.equalsIgnoreCase(name)) return n;
        }
        return null;
    }

    /** Copies the single-model file of the previous version in as the profile "default", only when the profiles folder does not exist yet. */
    public static void migrateLegacy(Path legacyFile, Path dir) {
        try {
            if (Files.exists(dir) || !Files.isRegularFile(legacyFile)) return;
            Files.createDirectories(dir);
            Files.copy(legacyFile, file(dir, "default"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // no migration; the user can create a fresh profile
        }
    }
}
