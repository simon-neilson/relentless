package app.relentless.bodyphoto;

/**
 * Stands in for the pose model on {@link SyntheticBody}: red pixels are the body, and the landmarks sit
 * at the body's fixed proportions within the red area.
 */
final class FakeLandmarker implements PoseLandmarker {

    /**
     * How much of the shoulders' and hips' span shows: 1 facing the camera, small side on. The
     * synthetic body is drawn the same either way, so a test of a side photo sets this.
     */
    static volatile double turn = 1;

    @Override
    public Detection detect(float[] rgb) {
        int n = SIZE;
        float[] mask = new float[n * n];
        int top = n, bottom = -1;
        double sumX = 0;
        int count = 0;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int o = (y * n + x) * 3;
                boolean body = rgb[o] > 0.5f && rgb[o + 2] < 0.5f;
                // Soft at the edges, like the model: the redder, the surer.
                mask[y * n + x] = (rgb[o] - rgb[o + 2]) * 12;
                if (body) {
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                    sumX += x + 0.5;
                    count++;
                }
            }
        }
        float[] xs = new float[LANDMARKS];
        float[] ys = new float[LANDMARKS];
        float[] visibility = new float[LANDMARKS];
        java.util.Arrays.fill(visibility, 5);
        if (count == 0) {
            return new Detection(xs, ys, visibility, 0.01f, mask);
        }
        double h = bottom + 1 - top;
        double cx = sumX / count;
        // Proportions match SyntheticBody.draw.
        set(xs, ys, 0, cx, top + 0.065 * h);
        for (int i = 1; i <= 8; i++) {
            set(xs, ys, i, cx + (i % 2 == 0 ? 0.02 : -0.02) * h, top + 0.05 * h);
        }
        set(xs, ys, 9, cx - 0.015 * h, top + 0.10 * h);
        set(xs, ys, 10, cx + 0.015 * h, top + 0.10 * h);
        pair(xs, ys, 11, cx, 0.12 * turn, top + 0.20 * h, h);
        pair(xs, ys, 13, cx, 0.195, top + 0.335 * h, h);
        for (int i = 15; i <= 21; i += 2) {
            pair(xs, ys, i, cx, 0.27, top + 0.46 * h, h);
        }
        pair(xs, ys, 23, cx, 0.07 * turn, top + 0.52 * h, h);
        pair(xs, ys, 25, cx, 0.075, top + 0.735 * h, h);
        pair(xs, ys, 27, cx, 0.08, top + 0.93 * h, h);
        pair(xs, ys, 29, cx, 0.08, top + 0.975 * h, h);
        pair(xs, ys, 31, cx, 0.09, top + 0.985 * h, h);
        for (int i = 33; i < LANDMARKS; i++) {
            set(xs, ys, i, cx, top + 0.5 * h);
        }
        return new Detection(xs, ys, visibility, 0.99f, mask);
    }

    private static void pair(float[] xs, float[] ys, int left, double cx, double half, double y, double h) {
        // MediaPipe's "left" is the person's left: on the right of a front photo.
        set(xs, ys, left, cx + half * h, y);
        set(xs, ys, left + 1, cx - half * h, y);
    }

    private static void set(float[] xs, float[] ys, int i, double x, double y) {
        xs[i] = (float) x;
        ys[i] = (float) y;
    }
}
