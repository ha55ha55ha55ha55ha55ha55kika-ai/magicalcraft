package com.kitkatvisuals.neuroaura;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Learns four habits from the player's own hits:
 *  - where the crosshair sits relative to the target's hitbox center at the moment of a hit (small MLP on situation features),
 *  - how charged the attack cooldown is when the player swings,
 *  - the gap in ticks between consecutive hits of one fight,
 *  - how fast the view was turning in the tick before the hit.
 */
public final class NeuroAuraModel {
    public static final int FEATURES = 5;
    private static final double OFFSET_SCALE = 20.0;
    private static final int REPLAY_CAPACITY = 2000;
    private static final int STEPS_PER_HIT = 8;
    private static final double LEARNING_RATE = 0.01;
    private static final String MAGIC = "NEUROAURA1";

    private final Mlp aim = new Mlp(FEATURES, 12, 2, 1234L);
    private final RunningStats cooldownAtHit = new RunningStats();
    private final RunningStats hitGapTicks = new RunningStats();
    private final RunningStats turnSpeedBeforeHit = new RunningStats();
    private final List<double[]> replayInputs = new ArrayList<>();
    private final List<double[]> replayTargets = new ArrayList<>();
    private final Random rng = new Random();
    private long hits;
    private double recentLoss = Double.NaN;

    public long hits() { return hits; }
    public double recentLoss() { return recentLoss; }
    public boolean ready(long minHits) { return hits >= minHits; }

    /**
     * @param features        AimMath.features(...) at the moment of the hit
     * @param offsetYaw       viewYaw - yawToTargetCenter at the hit, degrees
     * @param offsetPitch     viewPitch - pitchToTargetCenter at the hit, degrees
     * @param cooldown        attack cooldown progress 0..1 at the hit
     * @param gapTicks        ticks since the previous hit, or negative when this hit starts a new fight
     * @param turnSpeed       absolute yaw change in the tick before the hit, degrees
     */
    public void recordHit(double[] features, double offsetYaw, double offsetPitch,
                          double cooldown, int gapTicks, double turnSpeed) {
        if (features.length != FEATURES || !allFinite(features)
            || !Double.isFinite(offsetYaw) || !Double.isFinite(offsetPitch)
            || Math.abs(offsetYaw) > 45.0 || Math.abs(offsetPitch) > 45.0) {
            return;
        }
        double[] target = {offsetYaw / OFFSET_SCALE, offsetPitch / OFFSET_SCALE};
        replayInputs.add(features);
        replayTargets.add(target);
        if (replayInputs.size() > REPLAY_CAPACITY) {
            replayInputs.remove(0);
            replayTargets.remove(0);
        }
        hits++;

        int last = replayInputs.size() - 1;
        double loss = aim.train(features, target, LEARNING_RATE);
        for (int i = 1; i < STEPS_PER_HIT; i++) {
            int k = rng.nextInt(replayInputs.size());
            loss = aim.train(replayInputs.get(k), replayTargets.get(k), LEARNING_RATE);
        }
        recentLoss = loss;

        cooldownAtHit.add(AimMath.clamp(cooldown, 0.0, 1.0));
        if (gapTicks > 0 && gapTicks <= 40) hitGapTicks.add(gapTicks);
        turnSpeedBeforeHit.add(Math.min(turnSpeed, 120.0));
    }

    /** Predicted (yaw, pitch) offset in degrees from the target's hitbox center. */
    public double[] predictOffset(double[] features) {
        double[] y = aim.predict(features);
        return new double[] {
            AimMath.clamp(y[0] * OFFSET_SCALE, -45.0, 45.0),
            AimMath.clamp(y[1] * OFFSET_SCALE, -45.0, 45.0)
        };
    }

    public double sampleCooldownThreshold() { return AimMath.clamp(cooldownAtHit.sample(rng, 0.95), 0.0, 1.0); }
    public int sampleGapTicks() { return (int) Math.round(hitGapTicks.sample(rng, 10.0)); }
    public double sampleTurnStep() { return Math.max(2.0, turnSpeedBeforeHit.sample(rng, 20.0)); }

    public void save(Path file) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append(MAGIC).append('\n');
        sb.append(hits).append('\n');
        sb.append(join(aim.exportWeights())).append('\n');
        sb.append(join(cooldownAtHit.export())).append('\n');
        sb.append(join(hitGapTicks.export())).append('\n');
        sb.append(join(turnSpeedBeforeHit.export())).append('\n');
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Returns false when the file is missing or invalid; a file that fails midway can leave part of the statistics loaded, so discard the instance then. */
    public boolean load(Path file) {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 1_000_000) return false;
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (lines.size() < 6 || !MAGIC.equals(lines.get(0).trim())) return false;
            long loadedHits = Long.parseLong(lines.get(1).trim());
            if (loadedHits < 0) return false;
            if (!aim.importWeights(parse(lines.get(2)))) return false;
            if (!cooldownAtHit.importFrom(parse(lines.get(3)))) return false;
            if (!hitGapTicks.importFrom(parse(lines.get(4)))) return false;
            if (!turnSpeedBeforeHit.importFrom(parse(lines.get(5)))) return false;
            hits = loadedHits;
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static boolean allFinite(double[] v) {
        for (double d : v) if (!Double.isFinite(d)) return false;
        return true;
    }

    private static String join(double[] v) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(Double.toString(v[i]));
        }
        return sb.toString();
    }

    private static double[] parse(String line) {
        String[] parts = line.trim().split("\\s+");
        double[] v = new double[parts.length];
        for (int i = 0; i < parts.length; i++) v[i] = Double.parseDouble(parts[i]);
        return v;
    }
}
