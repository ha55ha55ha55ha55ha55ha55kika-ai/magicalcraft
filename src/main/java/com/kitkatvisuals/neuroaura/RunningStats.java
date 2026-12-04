package com.kitkatvisuals.neuroaura;

import java.util.Random;

/** Welford running mean and variance, with a Gaussian sampler clamped to the observed range. */
public final class RunningStats {
    private long count;
    private double mean;
    private double m2;
    private double min = Double.POSITIVE_INFINITY;
    private double max = Double.NEGATIVE_INFINITY;

    public void add(double value) {
        if (!Double.isFinite(value)) return;
        count++;
        double d = value - mean;
        mean += d / count;
        m2 += d * (value - mean);
        min = Math.min(min, value);
        max = Math.max(max, value);
    }

    public long count() { return count; }
    public double mean() { return mean; }
    public double std() { return count > 1 ? Math.sqrt(m2 / (count - 1)) : 0.0; }

    public double sample(Random rng, double fallback) {
        if (count < 2) return fallback;
        double v = mean + rng.nextGaussian() * std();
        return Math.max(min, Math.min(max, v));
    }

    public double[] export() { return new double[] {count, mean, m2, min, max}; }

    public boolean importFrom(double[] v) {
        if (v.length != 5) return false;
        for (double d : v) if (Double.isNaN(d)) return false;
        if (v[0] < 0 || v[0] > 1e9) return false;
        count = (long) v[0];
        mean = v[1];
        m2 = v[2];
        min = v[3];
        max = v[4];
        return true;
    }
}
