package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotoProcessor.Outline;
import app.relentless.bodyphoto.BodyPhotoProcessor.Vec;
import java.util.ArrayList;
import java.util.List;

/**
 * Whether a photo, often one taken earlier and chosen from the gallery, can be measured and compared
 * at all (FR-PHOTO-03). Each check refuses only what can't be put right: the processor already turns,
 * scales and centres the body and normalises its exposure. Thresholds are loose on purpose, since a
 * wrong refusal costs a photo that can't be taken again.
 */
final class PhotoChecks {

    private PhotoChecks() {}

    /**
     * Shoulder and hip spans against the torso's length: about 0.5 facing the camera, under 0.1 side
     * on. Below the first a front or back photo is refused, above the second a side photo is.
     */
    static final double FACING_AT_LEAST = 0.25;

    static final double SIDE_AT_MOST = 0.3;

    /** Another figure this share of the body's size or more is a second person. */
    static final double SECOND_PERSON_SHARE = 0.25;

    /** The body's mean brightness, 0 to 1, below which it's too dark to see its shape. */
    static final double DARKEST = 0.06;

    static final double BRIGHTEST = 0.97;

    /**
     * How wide the body's edge is, as a share of its height: the step across it over its steepest
     * slope. A sharp photo's edge is a pixel or two, about 0.002 of the height; beyond this the
     * outline can't be placed well.
     */
    static final double BLURRIEST = 0.012;

    /** Edges with less contrast than this against the background can't show blur. */
    private static final double MIN_EDGE_CONTRAST = 0.10;

    /** How facing the camera the body is (see {@link #FACING_AT_LEAST}). */
    static double facing(double[][] p, Vec up) {
        Vec across = up.perpendicular();
        double shoulders = Math.abs(span(p, BodyPhotoProcessor.LEFT_SHOULDER, BodyPhotoProcessor.RIGHT_SHOULDER)
                .dot(across));
        double hips = Math.abs(span(p, BodyPhotoProcessor.LEFT_HIP, BodyPhotoProcessor.RIGHT_HIP)
                .dot(across));
        Vec shoulderMid = mid(p, BodyPhotoProcessor.LEFT_SHOULDER, BodyPhotoProcessor.RIGHT_SHOULDER);
        Vec hipMid = mid(p, BodyPhotoProcessor.LEFT_HIP, BodyPhotoProcessor.RIGHT_HIP);
        double torso = Math.abs(shoulderMid.minus(hipMid).dot(up));
        return torso <= 0 ? 0 : (shoulders + hips) / 2 / torso;
    }

    /** Refuses a front or back photo that's side on, and a side photo that faces the camera. */
    static void checkPose(double[][] p, Vec up, BodyPose pose) {
        double facing = facing(p, up);
        if (pose.facing() && facing < FACING_AT_LEAST) {
            throw new BodyPhotoProcessor.Unusable(
                    "WRONG_POSE", "This looks like a side photo. Choose Side, or face the camera.");
        }
        if (!pose.facing() && facing > SIDE_AT_MOST) {
            throw new BodyPhotoProcessor.Unusable(
                    "WRONG_POSE", "This looks like a front or back photo. Choose that pose, or turn side on.");
        }
    }

    /** Finding the pose (FR-PHOTO-11): side on below this facing ratio, facing the camera above the next. */
    static final double SIDE_BELOW = 0.2;

    static final double FACING_ABOVE = 0.3;

    /** How sure the model is it sees the face, 0 to 1: below this it's the back of the head. */
    static final double NO_FACE = 0.2;

    /** A front photo needs at least this much face. */
    static final double SOME_FACE = 0.5;

    /** A back photo can't show more face than this. */
    static final double CLEAR_FACE = 0.8;

    /**
     * Which way the body faces (FR-PHOTO-11), for a photo added without a pose. Side on from how
     * narrow the shoulders and hips are; front or back from which side of the picture the person's
     * left shoulder and hip fall on (the right of a front photo, the left of a back one), and whether
     * the face shows. Refuses a photo that's half turned, or whose signs disagree, rather than guess.
     *
     * @param visibility each landmark's visibility, as a logit
     */
    static BodyPose findPose(double[][] p, float[] visibility, Vec up) {
        double facing = facing(p, up);
        if (facing < SIDE_BELOW) {
            return BodyPose.SIDE;
        }
        if (facing > FACING_ABOVE) {
            double face = (BodyPhotoProcessor.sigmoid(visibility[BodyPhotoProcessor.NOSE])
                            + BodyPhotoProcessor.sigmoid(visibility[LEFT_EYE])
                            + BodyPhotoProcessor.sigmoid(visibility[RIGHT_EYE]))
                    / 3;
            if (face < NO_FACE) {
                return BodyPose.BACK;
            }
            Vec across = up.perpendicular();
            double shoulders = span(p, BodyPhotoProcessor.LEFT_SHOULDER, BodyPhotoProcessor.RIGHT_SHOULDER)
                    .dot(across);
            double hips = span(p, BodyPhotoProcessor.LEFT_HIP, BodyPhotoProcessor.RIGHT_HIP)
                    .dot(across);
            if (shoulders > 0 && hips > 0 && face >= SOME_FACE) {
                return BodyPose.FRONT;
            }
            if (shoulders < 0 && hips < 0 && face < CLEAR_FACE) {
                return BodyPose.BACK;
            }
        }
        throw new BodyPhotoProcessor.Unusable(
                "UNCLEAR_POSE",
                "We couldn't tell which way you're facing. Add this one on its own and choose the pose,"
                        + " or use a photo square on to the camera or fully side on.");
    }

    /** MediaPipe's eye landmarks. */
    private static final int LEFT_EYE = 2;

    private static final int RIGHT_EYE = 5;

    /**
     * The model's outline over the whole photo, split into separate figures by size, largest first,
     * in the model's mask pixels.
     */
    static List<Integer> figures(float[] logits, int n) {
        boolean[] seen = new boolean[n * n];
        int[] queue = new int[n * n];
        List<Integer> sizes = new ArrayList<>();
        for (int start = 0; start < n * n; start++) {
            if (seen[start] || logits[start] <= 0) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seen[start] = true;
            while (head < tail) {
                int at = queue[head++];
                int x = at % n;
                int y = at / n;
                for (int k = 0; k < 4; k++) {
                    int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0);
                    int ny = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                    if (nx < 0 || ny < 0 || nx >= n || ny >= n) {
                        continue;
                    }
                    int o = ny * n + nx;
                    if (!seen[o] && logits[o] > 0) {
                        seen[o] = true;
                        queue[tail++] = o;
                    }
                }
            }
            sizes.add(tail);
        }
        sizes.sort((a, b) -> Integer.compare(b, a));
        return sizes;
    }

    /** Refuses a photo in which the model sees a second figure of about a person's size. */
    static void checkOnePerson(float[] wholePhotoLogits, int n) {
        List<Integer> sizes = figures(wholePhotoLogits, n);
        if (sizes.size() > 1 && sizes.get(1) >= SECOND_PERSON_SHARE * sizes.get(0)) {
            throw new BodyPhotoProcessor.Unusable(
                    "MORE_THAN_ONE_PERSON", "There's more than one person in the photo. Take one with only you in it.");
        }
    }

    /** Refuses a body too dark or too washed out to show its shape. */
    static void checkLight(float[] grey, int width, int height, Outline mask, double[] box) {
        double sum = 0;
        int count = 0;
        int steps = 64;
        for (int j = 0; j < steps; j++) {
            for (int i = 0; i < steps; i++) {
                double x = box[0] + (i + 0.5) / steps * (box[2] - box[0]);
                double y = box[1] + (j + 0.5) / steps * (box[3] - box[1]);
                int px = (int) x;
                int py = (int) y;
                if (px < 0 || py < 0 || px >= width || py >= height || mask.at(x, y) < 0.5) {
                    continue;
                }
                sum += grey[py * width + px];
                count++;
            }
        }
        if (count == 0) {
            return;
        }
        double mean = sum / count;
        if (mean < DARKEST) {
            throw new BodyPhotoProcessor.Unusable(
                    "TOO_DARK", "The photo is too dark to see your shape. Find more light.");
        }
        if (mean > BRIGHTEST) {
            throw new BodyPhotoProcessor.Unusable(
                    "TOO_BRIGHT",
                    "The photo is too washed out to see your shape. Avoid bright light behind the camera.");
        }
    }

    /**
     * How wide the body's edge is in the photo (see {@link #BLURRIEST}), as a share of the body's
     * height: the median over the sides of the body between the shoulders and the knees, where
     * the background contrasts enough to tell. NaN when no edge does.
     */
    static double edgeWidth(
            float[] grey, int width, int height, Outline mask, Vec shoulders, Vec knees, Vec up, double heightPx) {
        Vec across = up.perpendicular();
        double reach = Math.max(4, 0.02 * heightPx);
        List<Double> widths = new ArrayList<>();
        int rows = 40;
        for (int r = 0; r < rows; r++) {
            Vec centre = shoulders.plus(knees.minus(shoulders).times((r + 0.5) / rows));
            for (int side = -1; side <= 1; side += 2) {
                Vec out = across.times(side);
                double at = BodyPhotoProcessor.edge(mask, centre, out, heightPx);
                if (at <= 0 || at >= heightPx) {
                    continue;
                }
                double w = width(grey, width, height, centre.plus(out.times(at)), out, reach);
                if (!Double.isNaN(w)) {
                    widths.add(w / heightPx);
                }
            }
        }
        if (widths.size() < 6) {
            return Double.NaN;
        }
        double[] sorted =
                widths.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return sorted[sorted.length / 2];
    }

    /** Refuses a photo too blurred to place the body's edge. */
    static void checkSharp(double edgeWidth) {
        if (edgeWidth > BLURRIEST) {
            throw new BodyPhotoProcessor.Unusable(
                    "BLURRED", "The photo is too blurred to measure. Hold the phone still, or use the timer.");
        }
    }

    /**
     * The step across one edge over its steepest slope, in pixels: about 1 when sharp, about 2.5 σ
     * for a blur of σ pixels. NaN when its contrast is too low to tell.
     */
    private static double width(float[] grey, int w, int h, Vec edge, Vec out, double reach) {
        double step = 0.5;
        int n = (int) Math.ceil(reach * 2 / step);
        double[] profile = new double[n + 1];
        for (int k = 0; k <= n; k++) {
            Vec at = edge.plus(out.times(-reach + k * step));
            double v = sample(grey, w, h, at.x(), at.y());
            if (Double.isNaN(v)) {
                return Double.NaN;
            }
            profile[k] = v;
        }
        double contrast = Math.abs(profile[n] - profile[0]);
        if (contrast < MIN_EDGE_CONTRAST) {
            return Double.NaN;
        }
        // The steepest change over one pixel, both ways, since the background can be lighter or darker.
        double steepest = 0;
        int pixel = (int) Math.round(1 / step);
        for (int k = pixel; k <= n; k++) {
            steepest = Math.max(steepest, Math.abs(profile[k] - profile[k - pixel]));
        }
        return steepest <= 0 ? Double.NaN : Math.max(1, contrast / steepest);
    }

    private static double sample(float[] grey, int w, int h, double x, double y) {
        double u = x - 0.5;
        double v = y - 0.5;
        if (u < 0 || v < 0 || u > w - 1 || v > h - 1) {
            return Double.NaN;
        }
        int i = Math.min((int) u, w - 2);
        int j = Math.min((int) v, h - 2);
        double fu = u - i;
        double fv = v - j;
        return grey[j * w + i] * (1 - fu) * (1 - fv)
                + grey[j * w + i + 1] * fu * (1 - fv)
                + grey[(j + 1) * w + i] * (1 - fu) * fv
                + grey[(j + 1) * w + i + 1] * fu * fv;
    }

    private static Vec span(double[][] p, int left, int right) {
        return new Vec(p[left][0] - p[right][0], p[left][1] - p[right][1]);
    }

    private static Vec mid(double[][] p, int i, int j) {
        return new Vec((p[i][0] + p[j][0]) / 2, (p[i][1] + p[j][1]) / 2);
    }
}
