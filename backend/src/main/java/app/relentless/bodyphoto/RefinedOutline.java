package app.relentless.bodyphoto;

/**
 * The model's outline, sharpened against the photo itself with a guided filter (He, Sun and Tang,
 * 2013): where the body's edge shows in the photo, the outline moves onto it, to a fraction of a pixel.
 * Where it doesn't (skin against a wall of the same shade), it stays close to the model's. Held only for
 * the body's own area of the photo.
 */
final class RefinedOutline implements BodyPhotoProcessor.Outline {

    /** The filter's radius, in photo pixels, and how much edge contrast it needs to follow the photo. */
    static final int RADIUS = 6;

    static final double EPSILON = 0.0004;

    private final float[] alpha;
    private final int x0;
    private final int y0;
    private final int w;
    private final int h;

    private RefinedOutline(float[] alpha, int x0, int y0, int w, int h) {
        this.alpha = alpha;
        this.x0 = x0;
        this.y0 = y0;
        this.w = w;
        this.h = h;
    }

    /**
     * The body's box is where the model gives at least this confidence, widened below. Lower floors
     * catch stray specks in the crop's corners and make the box, and the memory it takes, far larger.
     */
    static final double FLOOR = 0.2;

    static RefinedOutline of(BodyPhotoProcessor.Mask model, float[] grey, int width, int height) {
        double[] box = model.extent(FLOOR);
        if (box.length == 0) {
            return new RefinedOutline(new float[1], 0, 0, 1, 1);
        }
        // The edge lies within a few of the model's pixels of the box, and the filter reaches RADIUS
        // either side of it, twice over.
        int pad = (int) Math.ceil(3 * model.pixel()) + 2 * RADIUS + 2;
        int left = (int) Math.max(0, Math.floor(box[0]) - pad);
        int top = (int) Math.max(0, Math.floor(box[1]) - pad);
        int right = (int) Math.min(width, Math.ceil(box[2]) + pad);
        int bottom = (int) Math.min(height, Math.ceil(box[3]) + pad);
        int w = Math.max(1, right - left);
        int h = Math.max(1, bottom - top);
        int n = w * h;
        // Arrays are reused as the filter goes, so that a large photo stays within a few copies.
        float[] guide = new float[n];
        float[] p = new float[n];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                p[y * w + x] = (float) model.at(left + x + 0.5, top + y + 0.5);
                guide[y * w + x] = grey[(top + y) * width + left + x];
            }
        }
        float[] scratch = new float[n];
        float[] meanI = boxMean(guide, w, h, scratch, new float[n]);
        float[] meanP = boxMean(p, w, h, scratch, new float[n]);
        // p becomes guide·p, then its mean, the covariance and finally a.
        for (int i = 0; i < n; i++) {
            p[i] *= guide[i];
        }
        float[] a = boxMean(p, w, h, scratch, p);
        float[] b = new float[n];
        for (int i = 0; i < n; i++) {
            b[i] = guide[i] * guide[i];
        }
        boxMean(b, w, h, scratch, b);
        for (int i = 0; i < n; i++) {
            double variance = b[i] - meanI[i] * meanI[i];
            double covariance = a[i] - meanI[i] * meanP[i];
            a[i] = (float) (covariance / (variance + EPSILON));
            b[i] = meanP[i] - a[i] * meanI[i];
        }
        meanI = null;
        meanP = null;
        boxMean(a, w, h, scratch, a);
        boxMean(b, w, h, scratch, b);
        for (int i = 0; i < n; i++) {
            a[i] = (float) Math.clamp(a[i] * guide[i] + b[i], 0, 1);
        }
        return new RefinedOutline(a, left, top, w, h);
    }

    @Override
    public double at(double x, double y) {
        double u = x - x0 - 0.5;
        double v = y - y0 - 0.5;
        if (u < -0.5 || v < -0.5 || u > w - 0.5 || v > h - 0.5) {
            return 0;
        }
        u = Math.clamp(u, 0, w - 1.0001);
        v = Math.clamp(v, 0, h - 1.0001);
        int i = (int) u;
        int j = (int) v;
        double fu = u - i;
        double fv = v - j;
        int o = j * w + i;
        int right = i + 1 < w ? 1 : 0;
        int down = j + 1 < h ? w : 0;
        return alpha[o] * (1 - fu) * (1 - fv)
                + alpha[o + right] * fu * (1 - fv)
                + alpha[o + down] * (1 - fu) * fv
                + alpha[o + down + right] * fu * fv;
    }

    /** The mean over a (2·RADIUS + 1)² square, clipped at the edges. */
    static float[] boxMean(float[] in, int w, int h) {
        return boxMean(in, w, h, new float[in.length], new float[in.length]);
    }

    /**
     * The same, in two passes through {@code scratch}, into {@code out}, which may be {@code in}.
     */
    static float[] boxMean(float[] in, int w, int h, float[] scratch, float[] out) {
        for (int y = 0; y < h; y++) {
            int row = y * w;
            double sum = 0;
            for (int x = 0; x < Math.min(w, RADIUS); x++) {
                sum += in[row + x];
            }
            for (int x = 0; x < w; x++) {
                int add = x + RADIUS;
                int drop = x - RADIUS - 1;
                if (add < w) {
                    sum += in[row + add];
                }
                if (drop >= 0) {
                    sum -= in[row + drop];
                }
                int count = Math.min(w, add + 1) - Math.max(0, drop + 1);
                scratch[row + x] = (float) (sum / count);
            }
        }
        for (int x = 0; x < w; x++) {
            double sum = 0;
            for (int y = 0; y < Math.min(h, RADIUS); y++) {
                sum += scratch[y * w + x];
            }
            for (int y = 0; y < h; y++) {
                int add = y + RADIUS;
                int drop = y - RADIUS - 1;
                if (add < h) {
                    sum += scratch[add * w + x];
                }
                if (drop >= 0) {
                    sum -= scratch[drop * w + x];
                }
                int count = Math.min(h, add + 1) - Math.max(0, drop + 1);
                out[y * w + x] = (float) (sum / count);
            }
        }
        return out;
    }
}
