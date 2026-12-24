package net.steampn.createhorsepower.blocks.crank;

/** Finite, mutually representable Create RPM / stress / capacity boundary. */
record PowerOutput(float rpm, float stress, float capacity) {
    static final PowerOutput ZERO = new PowerOutput(0, 0, 0);

    static boolean finiteFloat(double value) {
        return Double.isFinite(value) && Math.abs(value) <= Float.MAX_VALUE;
    }

    static boolean nonnegativeFloat(double value) {
        return finiteFloat(value) && value >= 0;
    }

    static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0;
    }

    static PowerOutput checked(double rpm, double stress) {
        if (!finiteFloat(rpm) || !nonnegativeFloat(stress)) return ZERO;
        float speed = (float) rpm;
        float requested = (float) stress;
        if (speed == 0) return ZERO;
        double ratio = stress / Math.abs((double) speed);
        if (!nonnegativeFloat(ratio)) return ZERO;
        float capacity = (float) ratio;
        if ((requested > 0 && capacity == 0) || !Float.isFinite(Math.abs(speed) * capacity)) return ZERO;
        return new PowerOutput(speed, requested, capacity);
    }

    static float stressFromCapacity(float speed, float capacity) {
        if (!Float.isFinite(speed) || !Float.isFinite(capacity) || capacity < 0) return 0;
        return finiteOrZero(Math.abs(speed) * capacity);
    }
}
