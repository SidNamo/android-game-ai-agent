package com.sidnamo.aiagent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Bounded tabular Q-learning; initialized locally, with no pretrained policy. */
public final class QTable {
    public static final int WAIT=0, FORWARD=1, LEFT=2, RIGHT=3, BACK=4, ACTIONS=5;
    private static final int LIMIT = 4096;
    private final LinkedHashMap<String, double[]> values = new LinkedHashMap<>(16, 0.75f, true);
    private final Random random;
    private long updates;

    public QTable(Random random) { this.random = random; }
    public long updates() { return updates; }

    private double[] row(String state) {
        double[] v = values.get(state);
        if (v != null) return v;
        if (values.size() >= LIMIT) values.remove(values.keySet().iterator().next());
        v = new double[ACTIONS];
        values.put(state, v);
        return v;
    }

    public int choose(String state, boolean[] allowed, boolean explore) {
        ArrayList<Integer> options = new ArrayList<>();
        for (int i=0;i<ACTIONS;i++) if (allowed[i]) options.add(i);
        if (options.isEmpty()) return WAIT;
        double epsilon = Math.max(0.08, 0.65 / (1.0 + updates / 300.0));
        if (explore && random.nextDouble() < epsilon) return options.get(random.nextInt(options.size()));
        double[] v = row(state);
        double max = -Double.MAX_VALUE;
        ArrayList<Integer> best = new ArrayList<>();
        for (int a : options) {
            if (v[a] > max) { max = v[a]; best.clear(); }
            if (v[a] == max) best.add(a);
        }
        return best.get(random.nextInt(best.size()));
    }

    public void learn(String state, int action, double reward, String next, boolean terminal, boolean[] allowedNext) {
        if (action < 0 || action >= ACTIONS || !Double.isFinite(reward)) return;
        double future = 0.0;
        if (!terminal && next != null) {
            double[] n = row(next);
            double best = -Double.MAX_VALUE;
            for (int i=0;i<ACTIONS;i++) if (allowedNext[i]) best = Math.max(best, n[i]);
            if (best != -Double.MAX_VALUE) future = best;
        }
        double[] v = row(state);
        v[action] += 0.2 * (reward + 0.95 * future - v[action]);
        updates++;
    }

    public String encode() {
        StringBuilder out = new StringBuilder().append(updates).append('\n');
        for (Map.Entry<String,double[]> e : values.entrySet()) {
            out.append(e.getKey());
            for (double v : e.getValue()) out.append(',').append(v);
            out.append('\n');
        }
        return out.toString();
    }

    public static QTable decode(String data, Random random) {
        QTable table = new QTable(random);
        if (data == null || data.isEmpty()) return table;
        try {
            String[] lines = data.split("\n");
            table.updates = Math.max(0, Long.parseLong(lines[0]));
            for (int i=1;i<lines.length && i<=LIMIT;i++) {
                String[] f = lines[i].split(",");
                if (f.length != ACTIONS+1 || !f[0].matches("[A-Za-z0-9:_-]{1,120}")) continue;
                double[] v = new double[ACTIONS];
                boolean valid = true;
                for (int a=0;a<ACTIONS;a++) {
                    v[a] = Double.parseDouble(f[a+1]);
                    valid &= Double.isFinite(v[a]) && Math.abs(v[a]) <= 200;
                }
                if (valid) table.values.put(f[0],v);
            }
        } catch (RuntimeException corrupt) { return new QTable(random); }
        return table;
    }
}
