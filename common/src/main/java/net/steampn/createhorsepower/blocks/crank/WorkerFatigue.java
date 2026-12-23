package net.steampn.createhorsepower.blocks.crank;

/** Deterministic loaded-worker clock; never derives work or recovery from wall time. */
record WorkerFatigue(int work, int rest) {
    static int shiftLimit(int shift, float workload) {
        if (shift == 0) return 0;
        return Math.max(1, Math.min(10_000_000, Math.round(shift * workload)));
    }

    WorkerFatigue tick(int shift, int duration, boolean loaded, boolean active) {
        if (shift == 0) return new WorkerFatigue(0, 0);
        if (!loaded) return this;
        if (rest > 0) return new WorkerFatigue(0, rest - 1);
        if (!active) return new WorkerFatigue(Math.max(0, work - 1), 0);
        if (work >= shift - 1) return new WorkerFatigue(0, duration);
        return new WorkerFatigue(work + 1, 0);
    }

    WorkerFatigue feed(int ticks) {
        return new WorkerFatigue(work, Math.max(0, rest - ticks));
    }

    /** Capacity-only linear curve, quantized to 1% to bound kinetic recalculations. */
    float stressFactor(int shift, float start, float minimum) {
        if (shift == 0 || minimum == 1 || rest > 0) return 1;
        float progress = Math.max(0, Math.min(1, work / (float) shift));
        float curve = Math.max(0, (progress - start) / (1 - start));
        return Math.max(minimum, Math.round((1 - curve * (1 - minimum)) * 100) / 100f);
    }
}
