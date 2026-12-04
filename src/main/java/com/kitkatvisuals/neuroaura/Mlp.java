package com.kitkatvisuals.neuroaura;

import java.util.Random;

/** Small fully connected network: tanh hidden layer, linear output, plain SGD. No dependencies. */
public final class Mlp {
    private final int inputs;
    private final int hidden;
    private final int outputs;
    private final double[] w1;
    private final double[] b1;
    private final double[] w2;
    private final double[] b2;

    public Mlp(int inputs, int hidden, int outputs, long seed) {
        if (inputs <= 0 || hidden <= 0 || outputs <= 0) {
            throw new IllegalArgumentException("layer sizes must be positive");
        }
        this.inputs = inputs;
        this.hidden = hidden;
        this.outputs = outputs;
        w1 = new double[hidden * inputs];
        b1 = new double[hidden];
        w2 = new double[outputs * hidden];
        b2 = new double[outputs];
        Random rng = new Random(seed);
        double s1 = Math.sqrt(1.0 / inputs);
        double s2 = Math.sqrt(1.0 / hidden);
        for (int i = 0; i < w1.length; i++) w1[i] = rng.nextGaussian() * s1;
        for (int i = 0; i < w2.length; i++) w2[i] = rng.nextGaussian() * s2;
    }

    public int inputs() { return inputs; }
    public int hidden() { return hidden; }
    public int outputs() { return outputs; }

    public double[] predict(double[] x) {
        double[] h = new double[hidden];
        double[] y = new double[outputs];
        forward(x, h, y);
        return y;
    }

    /** One SGD step on a single sample. Returns the mean squared error before the update. */
    public double train(double[] x, double[] target, double learningRate) {
        if (target.length != outputs) throw new IllegalArgumentException("target size");
        double[] h = new double[hidden];
        double[] y = new double[outputs];
        forward(x, h, y);

        double[] dy = new double[outputs];
        double loss = 0;
        for (int o = 0; o < outputs; o++) {
            double e = y[o] - target[o];
            dy[o] = e;
            loss += e * e;
        }

        double[] dh = new double[hidden];
        for (int j = 0; j < hidden; j++) {
            double sum = 0;
            for (int o = 0; o < outputs; o++) sum += dy[o] * w2[o * hidden + j];
            dh[j] = sum * (1.0 - h[j] * h[j]);
        }

        for (int o = 0; o < outputs; o++) {
            for (int j = 0; j < hidden; j++) w2[o * hidden + j] -= learningRate * dy[o] * h[j];
            b2[o] -= learningRate * dy[o];
        }
        for (int j = 0; j < hidden; j++) {
            for (int i = 0; i < inputs; i++) w1[j * inputs + i] -= learningRate * dh[j] * x[i];
            b1[j] -= learningRate * dh[j];
        }
        return loss / outputs;
    }

    public double[] exportWeights() {
        double[] all = new double[w1.length + b1.length + w2.length + b2.length];
        int p = 0;
        p = copyOut(w1, all, p);
        p = copyOut(b1, all, p);
        p = copyOut(w2, all, p);
        copyOut(b2, all, p);
        return all;
    }

    /** Returns false and leaves the network unchanged if the size is wrong or any value is not finite. */
    public boolean importWeights(double[] all) {
        if (all.length != w1.length + b1.length + w2.length + b2.length) return false;
        for (double v : all) if (!Double.isFinite(v)) return false;
        int p = 0;
        p = copyIn(all, p, w1);
        p = copyIn(all, p, b1);
        p = copyIn(all, p, w2);
        copyIn(all, p, b2);
        return true;
    }

    private void forward(double[] x, double[] h, double[] y) {
        if (x.length != inputs) throw new IllegalArgumentException("input size");
        for (int j = 0; j < hidden; j++) {
            double sum = b1[j];
            for (int i = 0; i < inputs; i++) sum += w1[j * inputs + i] * x[i];
            h[j] = Math.tanh(sum);
        }
        for (int o = 0; o < outputs; o++) {
            double sum = b2[o];
            for (int j = 0; j < hidden; j++) sum += w2[o * hidden + j] * h[j];
            y[o] = sum;
        }
    }

    private static int copyOut(double[] src, double[] dst, int pos) {
        System.arraycopy(src, 0, dst, pos, src.length);
        return pos + src.length;
    }

    private static int copyIn(double[] src, int pos, double[] dst) {
        System.arraycopy(src, pos, dst, 0, dst.length);
        return pos + dst.length;
    }
}
