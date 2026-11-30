package app.relentless.bodyphoto;

import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.WritableRaster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Turns one body photo into what's kept: a processed image and its figures (SPEC §4.17, FR-PHOTO-03 to
 * FR-PHOTO-06). Everything happens in memory, and the caller discards the original afterwards.
 *
 * <ol>
 *   <li>The pose model finds the body's landmarks and outline, refining its crop three times.
 *   <li>Widths (front, back) or depths (side) are measured across the outline at levels set by the
 *       landmarks, with edges placed to a fraction of a pixel, as fractions of the body's height.
 *   <li>The image is turned, scaled and centred into a standard frame, with the background, the head
 *       and colour removed, exposure normalised and very fine detail softened.
 * </ol>
 *
 * <p>Not thread-safe across calls that share a landmarker; {@link BodyPhotoService} runs one at a
 * time.
 */
final class BodyPhotoProcessor {

    /** The processed image's size (FR-PHOTO-05). */
    static final int OUT_WIDTH = 720;

    static final int OUT_HEIGHT = 960;

    /** Where the shoulders and the ankles sit in the processed image, as a share of its height. */
    static final double SHOULDER_LINE = 0.16;

    static final double ANKLE_LINE = 0.86;

    /** How fine a detail is softened away, on the body (FR-PHOTO-04). */
    static final double DETAIL_MM = 3.0;

    /** Where the head is cut off: this far from the mouth to the shoulders (FR-PHOTO-04). */
    static final double NECK_CUT = 0.6;

    /** Used for the blur's size when the profile has no height. */
    static final double DEFAULT_HEIGHT_MM = 1750;

    // MediaPipe pose landmarks.
    static final int NOSE = 0;
    static final int MOUTH_LEFT = 9;
    static final int MOUTH_RIGHT = 10;
    static final int LEFT_SHOULDER = 11;
    static final int RIGHT_SHOULDER = 12;
    static final int LEFT_ELBOW = 13;
    static final int RIGHT_ELBOW = 14;
    static final int LEFT_HIP = 23;
    static final int RIGHT_HIP = 24;
    static final int LEFT_KNEE = 25;
    static final int RIGHT_KNEE = 26;
    static final int LEFT_ANKLE = 27;
    static final int RIGHT_ANKLE = 28;
    static final int LEFT_HEEL = 29;
    static final int RIGHT_HEEL = 30;
    static final int LEFT_FOOT = 31;
    static final int RIGHT_FOOT = 32;

    /** Elbow, wrist and index finger, each side: an arm or hand beside a level makes its width unreliable. */
    private static final int[][] FOREARMS = {{13, 15, 19}, {14, 16, 20}};

    /** The landmarks that must be in frame for a photo to be measured. */
    private static final int[] REQUIRED = {
        NOSE,
        LEFT_SHOULDER,
        RIGHT_SHOULDER,
        LEFT_HIP,
        RIGHT_HIP,
        LEFT_KNEE,
        RIGHT_KNEE,
        LEFT_ANKLE,
        RIGHT_ANKLE,
        LEFT_HEEL,
        RIGHT_HEEL,
        LEFT_FOOT,
        RIGHT_FOOT
    };

    private static final int REFINEMENTS = 3;
    private static final double CROP_MARGIN = 1.4;
    private static final int BAND_SAMPLES = 24;
    private static final double STEP = 0.25;

    /** How far an edge found by the model may be out, in the model's own mask pixels. */
    private static final double MASK_EDGE_PX = 0.35;

    /** A body smaller than this share of the photo's height is too far away to measure well. */
    private static final double MIN_BODY_SHARE = 0.45;

    private final PoseLandmarker landmarker;

    BodyPhotoProcessor(PoseLandmarker landmarker) {
        this.landmarker = landmarker;
    }

    /** Why a photo couldn't be processed. Nothing is kept. */
    static final class Unusable extends RuntimeException {
        private final String reason;

        Unusable(String reason, String message) {
            super(message);
            this.reason = reason;
        }

        String reason() {
            return reason;
        }
    }

    /** The processed image, a PNG of grey and alpha, and its figures. */
    record Result(byte[] png, BodyFigures figures) {}

    /**
     * @param argb the photo's pixels, in rows; cleared before this returns, so no copy of the original
     *     outlives the call
     * @param chosen the pose the person chose, or null to find it from the body (FR-PHOTO-11)
     * @param heightMm the person's height, for the blur's size only; null if unknown
     * @throws Unusable when there's no whole body to measure, or the pose can't be told
     */
    Result process(int[] argb, int width, int height, BodyPose chosen, Double heightMm) {
        try {
            float[] grey = grey(argb);
            Located body = locate(argb, width, height);
            Arrays.fill(argb, 0);
            PhotoChecks.checkOnePerson(body.wholePhoto(), PoseLandmarker.SIZE);
            Mask model = new Mask(body.detection().mask(), body.roiX(), body.roiY(), body.roiSize());
            double[][] p = body.points();
            checkWhole(p, width, height);

            Vec ankles = mid(p, LEFT_ANKLE, RIGHT_ANKLE);
            Vec shoulders = mid(p, LEFT_SHOULDER, RIGHT_SHOULDER);
            Vec hips = mid(p, LEFT_HIP, RIGHT_HIP);
            Vec knees = mid(p, LEFT_KNEE, RIGHT_KNEE);
            Vec mouth = mid(p, MOUTH_LEFT, MOUTH_RIGHT);
            Vec up = shoulders.minus(ankles).unit();
            BodyPose pose;
            if (chosen == null) {
                pose = PhotoChecks.findPose(p, body.detection().visibility(), up);
            } else {
                pose = chosen;
                PhotoChecks.checkPose(p, up, pose);
            }
            double[] box = model.extent(0.5);
            if (box.length > 0) {
                PhotoChecks.checkLight(grey, width, height, model, box);
            }
            Outline mask = RefinedOutline.of(model, grey, width, height);

            double top = headTop(mask, pt(p, NOSE), up, height);
            double sole = sole(mask, p, up, height);
            double heightPx = top - sole;
            if (heightPx < MIN_BODY_SHARE * height) {
                throw new Unusable(
                        "TOO_FAR", "You're too far away. Come a little closer, with your feet still in frame.");
            }

            PhotoChecks.checkSharp(PhotoChecks.edgeWidth(grey, width, height, mask, shoulders, knees, up, heightPx));
            double torso = shoulders.minus(hips).dot(up);
            Double legs = torso > 0 ? round(hips.minus(ankles).dot(up) / torso, 4) : null;

            Map<String, BodyFigures.Level> levels =
                    measure(mask, p, pose, shoulders, hips, mouth, heightPx, body.roiSize());

            Transform transform = Transform.fit(ankles, shoulders, hips);
            double scaleMm = (heightMm == null ? DEFAULT_HEIGHT_MM : heightMm) / (heightPx * transform.scale());
            double neckCut = transform
                    .apply(mouth.plus(shoulders.minus(mouth).times(NECK_CUT)))
                    .y();
            byte[] png = render(grey, width, height, mask, transform, neckCut, DETAIL_MM / scaleMm);
            Arrays.fill(grey, 0);

            BodyFigures.Frame frame = new BodyFigures.Frame(
                    width,
                    height,
                    OUT_WIDTH,
                    OUT_HEIGHT,
                    transform.a(),
                    transform.b(),
                    transform.c(),
                    transform.d(),
                    transform.e(),
                    transform.f());
            return new Result(
                    png,
                    new BodyFigures(
                            BodyFigures.VERSION,
                            pose,
                            round(heightPx, 2),
                            levels,
                            frame,
                            round(body.detection().presence(), 4),
                            legs));
        } finally {
            Arrays.fill(argb, 0);
        }
    }

    // --- Finding the body ---

    /** @param wholePhoto the model's outline over the whole photo, from its first look */
    private record Located(
            PoseLandmarker.Detection detection,
            double roiX,
            double roiY,
            double roiSize,
            double[][] points,
            float[] wholePhoto) {}

    private Located locate(int[] argb, int width, int height) {
        double size = Math.max(width, height);
        double x0 = (width - size) / 2;
        double y0 = (height - size) / 2;
        Located found = null;
        float[] wholePhoto = null;
        for (int i = 0; i < REFINEMENTS; i++) {
            PoseLandmarker.Detection d = landmarker.detect(crop(argb, width, height, x0, y0, size));
            if (wholePhoto == null) {
                wholePhoto = d.mask();
            }
            // The presence output is already a probability.
            if (d.presence() < 0.5) {
                throw new Unusable(
                        "NO_BODY", "We couldn't find a body. Stand in the outline, with your whole body in frame.");
            }
            double[][] points = new double[PoseLandmarker.LANDMARKS][2];
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            for (int j = 0; j < PoseLandmarker.LANDMARKS; j++) {
                points[j][0] = x0 + d.x()[j] / PoseLandmarker.SIZE * size;
                points[j][1] = y0 + d.y()[j] / PoseLandmarker.SIZE * size;
                if (j < 33) {
                    minX = Math.min(minX, points[j][0]);
                    maxX = Math.max(maxX, points[j][0]);
                    minY = Math.min(minY, points[j][1]);
                    maxY = Math.max(maxY, points[j][1]);
                }
            }
            found = new Located(d, x0, y0, size, points, wholePhoto);
            size = Math.max(maxX - minX, maxY - minY) * CROP_MARGIN;
            x0 = (minX + maxX) / 2 - size / 2;
            y0 = (minY + maxY) / 2 - size / 2;
        }
        return found;
    }

    /** A square of the photo scaled to the model's input, averaging 3 × 3 samples per pixel. */
    static float[] crop(int[] argb, int width, int height, double x0, double y0, double size) {
        int n = PoseLandmarker.SIZE;
        float[] out = new float[n * n * 3];
        double scale = size / n;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                double r = 0, g = 0, b = 0;
                for (int sy = 0; sy < 3; sy++) {
                    for (int sx = 0; sx < 3; sx++) {
                        double x = x0 + (i + (sx + 0.5) / 3) * scale - 0.5;
                        double y = y0 + (j + (sy + 0.5) / 3) * scale - 0.5;
                        int c = sampleArgb(argb, width, height, x, y);
                        r += (c >> 16) & 0xff;
                        g += (c >> 8) & 0xff;
                        b += c & 0xff;
                    }
                }
                int o = (j * n + i) * 3;
                out[o] = (float) (r / 9 / 255);
                out[o + 1] = (float) (g / 9 / 255);
                out[o + 2] = (float) (b / 9 / 255);
            }
        }
        return out;
    }

    /** Bilinear; black outside the photo. */
    private static int sampleArgb(int[] argb, int width, int height, double x, double y) {
        int x1 = (int) Math.floor(x);
        int y1 = (int) Math.floor(y);
        double fx = x - x1;
        double fy = y - y1;
        double r = 0, g = 0, b = 0;
        for (int k = 0; k < 4; k++) {
            int xx = x1 + (k & 1);
            int yy = y1 + (k >> 1);
            double w = ((k & 1) == 0 ? 1 - fx : fx) * ((k >> 1) == 0 ? 1 - fy : fy);
            if (xx < 0 || yy < 0 || xx >= width || yy >= height || w == 0) {
                continue;
            }
            int c = argb[yy * width + xx];
            r += w * ((c >> 16) & 0xff);
            g += w * ((c >> 8) & 0xff);
            b += w * (c & 0xff);
        }
        return ((int) Math.round(r) << 16) | ((int) Math.round(g) << 8) | (int) Math.round(b);
    }

    private static void checkWhole(double[][] p, int width, int height) {
        for (int i : REQUIRED) {
            double x = p[i][0];
            double y = p[i][1];
            if (x < 1 || y < 1 || x > width - 2 || y > height - 2) {
                throw new Unusable(
                        "NOT_WHOLE_BODY",
                        "Part of your body is out of frame. Step back so you're inside the outline, feet included.");
            }
        }
    }

    // --- The outline ---

    /** How sure we are that a point of the photo is the body, 0 to 1. Points are continuous. */
    interface Outline {
        double at(double x, double y);

        default double at(Vec p) {
            return at(p.x(), p.y());
        }
    }

    /** The model's outline, as logits over its crop, read anywhere in the photo. */
    static final class Mask implements Outline {
        private final float[] logits;
        private final double x0;
        private final double y0;
        private final double size;

        Mask(float[] logits, double x0, double y0, double size) {
            this.logits = logits;
            this.x0 = x0;
            this.y0 = y0;
            this.size = size;
        }

        @Override
        public double at(double x, double y) {
            int n = PoseLandmarker.SIZE;
            // Points are continuous: pixel i of the photo spans i to i + 1.
            double u = (x - x0) / size * n - 0.5;
            double v = (y - y0) / size * n - 0.5;
            if (u < -0.5 || v < -0.5 || u > n - 0.5 || v > n - 0.5) {
                return 0;
            }
            u = Math.clamp(u, 0, n - 1);
            v = Math.clamp(v, 0, n - 1);
            int i = Math.min((int) u, n - 2);
            int j = Math.min((int) v, n - 2);
            double fu = u - i;
            double fv = v - j;
            double l = logits[j * n + i] * (1 - fu) * (1 - fv)
                    + logits[j * n + i + 1] * fu * (1 - fv)
                    + logits[(j + 1) * n + i] * (1 - fu) * fv
                    + logits[(j + 1) * n + i + 1] * fu * fv;
            return sigmoid(l);
        }

        /** The size of one of the model's mask pixels, in photo pixels. */
        double pixel() {
            return size / PoseLandmarker.SIZE;
        }

        /** The model's crop, in photo pixels: left, top and side. */
        double[] roi() {
            return new double[] {x0, y0, size};
        }

        /**
         * The box around everything the model gives at least {@code floor} confidence, in photo
         * pixels: left, top, right and bottom. Empty when there's nothing.
         */
        double[] extent(double floor) {
            int n = PoseLandmarker.SIZE;
            double logit = Math.log(floor / (1 - floor));
            int minI = n;
            int minJ = n;
            int maxI = -1;
            int maxJ = -1;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    if (logits[j * n + i] >= logit) {
                        minI = Math.min(minI, i);
                        maxI = Math.max(maxI, i);
                        minJ = Math.min(minJ, j);
                        maxJ = Math.max(maxJ, j);
                    }
                }
            }
            if (maxI < 0) {
                return new double[0];
            }
            double cell = pixel();
            // A mask pixel's value reaches half a pixel either side of its centre.
            return new double[] {
                x0 + (minI - 0.5) * cell, y0 + (minJ - 0.5) * cell, x0 + (maxI + 1.5) * cell, y0 + (maxJ + 1.5) * cell
            };
        }
    }

    /**
     * Walks from {@code from} along {@code direction} until the outline ends, and returns how far,
     * placing the edge between samples where the model's confidence crosses one half.
     */
    static double edge(Outline mask, Vec from, Vec direction, double limit) {
        double previous = mask.at(from);
        if (previous < 0.5) {
            return 0;
        }
        for (double t = STEP; t <= limit; t += STEP) {
            double here = mask.at(from.plus(direction.times(t)));
            if (here < 0.5) {
                double share = (previous - 0.5) / (previous - here);
                return t - STEP + share * STEP;
            }
            previous = here;
        }
        return limit;
    }

    private static double headTop(Outline mask, Vec nose, Vec up, int height) {
        double reach = edge(mask, nose, up, height);
        Vec top = nose.plus(up.times(reach));
        if (top.y() < 2) {
            throw new Unusable("NOT_WHOLE_BODY", "The top of your head is out of frame. Step back a little.");
        }
        return top.dot(up);
    }

    private static double sole(Outline mask, double[][] p, Vec up, int height) {
        double lowest = Double.MAX_VALUE;
        Vec down = up.times(-1);
        for (int i : new int[] {LEFT_HEEL, RIGHT_HEEL, LEFT_FOOT, RIGHT_FOOT}) {
            Vec from = pt(p, i);
            double reach = edge(mask, from, down, 200);
            Vec sole = from.plus(down.times(reach));
            if (sole.y() > height - 2) {
                throw new Unusable(
                        "NOT_WHOLE_BODY", "Your feet are out of frame. Step back so they're inside the outline.");
            }
            lowest = Math.min(lowest, sole.dot(up));
        }
        return lowest;
    }

    // --- Measuring ---

    private record Run(double width, double left, double right) {}

    /** The outline's width across {@code at}, perpendicular to {@code along}; null if {@code at} is outside it. */
    private static Run run(Outline mask, Vec at, Vec along, double limit) {
        if (mask.at(at) < 0.5) {
            return null;
        }
        Vec across = along.perpendicular();
        double right = edge(mask, at, across, limit);
        double left = edge(mask, at, across.times(-1), limit);
        return new Run(left + right, -left, right);
    }

    private Map<String, BodyFigures.Level> measure(
            Outline mask,
            double[][] p,
            BodyPose pose,
            Vec shoulders,
            Vec hips,
            Vec mouth,
            double heightPx,
            double roi) {
        Map<String, BodyFigures.Level> levels = new LinkedHashMap<>();
        Vec torso = shoulders.minus(hips).unit();
        double edgePx = MASK_EDGE_PX * roi / PoseLandmarker.SIZE;
        double limit = heightPx * 0.6;

        Band neck = (t) -> run(mask, mouth.plus(shoulders.minus(mouth).times(t)), torso, limit);
        Band onTorso = (t) -> run(mask, shoulders.plus(hips.minus(shoulders).times(t)), torso, limit);

        levels.put("neck", band(neck, 0.35, 0.8, false, heightPx, edgePx, null));
        levels.put("shoulders", band(onTorso, 0.03, 0.15, true, heightPx, edgePx, null));
        Touching arms = pose.facing()
                ? (t, run) -> armsNear(p, shoulders.plus(hips.minus(shoulders).times(t)), torso, run, heightPx)
                : null;
        // Below the armpits the torso is narrower than the shoulder joints; a run that reaches past them
        // has met an arm.
        Touching armsOrPastShoulders = pose.facing()
                ? (t, run) -> arms.at(t, run)
                        || pastShoulders(p, shoulders.plus(hips.minus(shoulders).times(t)), torso, run, heightPx)
                : null;
        levels.put("chest", band(onTorso, 0.20, 0.35, true, heightPx, edgePx, armsOrPastShoulders));
        levels.put(
                "upperArm",
                pose.facing() ? upperArm(mask, p, heightPx, edgePx) : BodyFigures.Level.excluded("SIDE_POSE"));
        levels.put("waist", band(onTorso, 0.50, 0.85, false, heightPx, edgePx, armsOrPastShoulders));
        levels.put("hips", band(onTorso, 0.85, 1.12, true, heightPx, edgePx, arms));
        levels.put("thigh", thigh(mask, p, pose, heightPx, edgePx));
        return levels;
    }

    @FunctionalInterface
    private interface Band {
        Run at(double t);
    }

    @FunctionalInterface
    private interface Touching {
        boolean at(double t, Run run);
    }

    /**
     * The widest or narrowest width in a band, steadied by taking the middle of the three samples around
     * it. Its ± combines how far the model's edges may be out with how much the width changes if the
     * level is placed a sample higher or lower.
     */
    private static BodyFigures.Level band(
            Band band, double from, double to, boolean widest, double heightPx, double edgePx, Touching touching) {
        return band(band, from, to, widest, heightPx, edgePx, touching, "ARMS_TOUCHING");
    }

    private static BodyFigures.Level band(
            Band band,
            double from,
            double to,
            boolean widest,
            double heightPx,
            double edgePx,
            Touching touching,
            String touchingReason) {
        double[] widths = new double[BAND_SAMPLES];
        int best = -1;
        int touched = 0;
        for (int i = 0; i < BAND_SAMPLES; i++) {
            double t = from + (to - from) * i / (BAND_SAMPLES - 1);
            Run r = band.at(t);
            // Where an arm or the other thigh has merged with the outline, the width isn't the body's.
            if (r != null && touching != null && touching.at(t, r)) {
                touched++;
                r = null;
            }
            if (r == null) {
                widths[i] = Double.NaN;
                continue;
            }
            widths[i] = r.width();
            if (best < 0 || (widest ? r.width() > widths[best] : r.width() < widths[best])) {
                best = i;
            }
        }
        int measured = 0;
        for (double w : widths) {
            measured += Double.isNaN(w) ? 0 : 1;
        }
        if (measured < BAND_SAMPLES / 3) {
            return BodyFigures.Level.excluded(touched > 0 ? touchingReason : "NOT_FOUND");
        }
        List<Double> near = new ArrayList<>();
        for (int i = Math.max(0, best - 1); i <= Math.min(BAND_SAMPLES - 1, best + 1); i++) {
            if (!Double.isNaN(widths[i])) {
                near.add(widths[i]);
            }
        }
        near.sort(Double::compare);
        double value = near.get(near.size() / 2);
        double spread = (near.getLast() - near.getFirst()) / 2;
        double plusMinus = Math.hypot(spread, edgePx * Math.sqrt(2));
        return BodyFigures.Level.of(round(value / heightPx, 5), round(plusMinus / heightPx, 5));
    }

    /**
     * Whether an arm or hand sits beside this run, close enough to have merged with it: any point along
     * either forearm or hand within a short way of the level, and inside the run or just beyond it.
     */
    private static boolean armsNear(double[][] p, Vec at, Vec along, Run run, double heightPx) {
        Vec across = along.perpendicular();
        double margin = heightPx * 0.015;
        for (int[] arm : FOREARMS) {
            for (int k = 0; k + 1 < arm.length; k++) {
                Vec from = pt(p, arm[k]);
                Vec to = pt(p, arm[k + 1]);
                for (int s = 0; s <= 4; s++) {
                    Vec d = from.plus(to.minus(from).times(s / 4.0)).minus(at);
                    if (Math.abs(d.dot(along)) < heightPx * 0.03) {
                        double x = d.dot(across);
                        if (x > run.left() - margin && x < run.right() + margin) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean pastShoulders(double[][] p, Vec at, Vec along, Run run, double heightPx) {
        Vec across = along.perpendicular();
        double a = pt(p, LEFT_SHOULDER).minus(at).dot(across);
        double b = pt(p, RIGHT_SHOULDER).minus(at).dot(across);
        double margin = heightPx * 0.01;
        return run.left() < Math.min(a, b) - margin || run.right() > Math.max(a, b) + margin;
    }

    private static BodyFigures.Level upperArm(Outline mask, double[][] p, double heightPx, double edgePx) {
        List<BodyFigures.Level> arms = new ArrayList<>();
        for (int[] arm : new int[][] {{LEFT_SHOULDER, LEFT_ELBOW}, {RIGHT_SHOULDER, RIGHT_ELBOW}}) {
            Vec shoulder = pt(p, arm[0]);
            Vec elbow = pt(p, arm[1]);
            Vec along = elbow.minus(shoulder).unit();
            BodyFigures.Level level = band(
                    (t) -> run(mask, shoulder.plus(elbow.minus(shoulder).times(t)), along, heightPx * 0.2),
                    0.35,
                    0.65,
                    true,
                    heightPx,
                    edgePx,
                    null);
            // An upper arm is well under a tenth of the height across; wider means it met the body.
            if (level.ratio() != null && level.ratio() > 0.11) {
                level = BodyFigures.Level.excluded("ARMS_TOUCHING");
            }
            arms.add(level);
        }
        return combine(arms);
    }

    private static BodyFigures.Level thigh(Outline mask, double[][] p, BodyPose pose, double heightPx, double edgePx) {
        if (!pose.facing()) {
            Vec hip = mid(p, LEFT_HIP, RIGHT_HIP);
            Vec knee = mid(p, LEFT_KNEE, RIGHT_KNEE);
            Vec along = hip.minus(knee).unit();
            return band(
                    (t) -> run(mask, hip.plus(knee.minus(hip).times(t)), along, heightPx * 0.3),
                    0.15,
                    0.35,
                    true,
                    heightPx,
                    edgePx,
                    null);
        }
        List<BodyFigures.Level> legs = new ArrayList<>();
        int[][] sides = {{LEFT_HIP, LEFT_KNEE, RIGHT_HIP, RIGHT_KNEE}, {RIGHT_HIP, RIGHT_KNEE, LEFT_HIP, LEFT_KNEE}};
        for (int[] leg : sides) {
            Vec hip = pt(p, leg[0]);
            Vec knee = pt(p, leg[1]);
            Vec otherHip = pt(p, leg[2]);
            Vec otherKnee = pt(p, leg[3]);
            Vec along = hip.minus(knee).unit();
            BodyFigures.Level level = band(
                    (t) -> run(mask, hip.plus(knee.minus(hip).times(t)), along, heightPx * 0.3),
                    0.15,
                    0.35,
                    true,
                    heightPx,
                    edgePx,
                    (t, r) -> {
                        // Thighs that touch merge into one run, which reaches the other thigh's middle.
                        Vec at = hip.plus(knee.minus(hip).times(t));
                        Vec other = otherHip.plus(otherKnee.minus(otherHip).times(t));
                        double x = other.minus(at).dot(along.perpendicular());
                        return x > r.left() && x < r.right();
                    },
                    "THIGHS_TOUCHING");
            legs.add(level);
        }
        return combine(legs);
    }

    /** The mean of two sides' figures, or the one that was measured. */
    private static BodyFigures.Level combine(List<BodyFigures.Level> sides) {
        List<BodyFigures.Level> measured =
                sides.stream().filter(l -> l.ratio() != null).toList();
        if (measured.isEmpty()) {
            return sides.getFirst();
        }
        if (measured.size() == 1) {
            return measured.getFirst();
        }
        double mean = (measured.get(0).ratio() + measured.get(1).ratio()) / 2;
        double pm = Math.hypot(measured.get(0).plusMinus(), measured.get(1).plusMinus()) / 2;
        // Left and right legitimately differ a little; their difference only widens the ± when large.
        double gap = Math.abs(measured.get(0).ratio() - measured.get(1).ratio()) / 2;
        return BodyFigures.Level.of(round(mean, 5), round(Math.max(pm, gap / 2), 5));
    }

    // --- The processed image ---

    /**
     * The standard frame: ankles-to-shoulders upright, that distance the same in every image, hips
     * centred (FR-PHOTO-05). {@code a…f} map the photo onto the image.
     */
    record Transform(double a, double b, double c, double d, double e, double f) {

        static Transform fit(Vec ankles, Vec shoulders, Vec hips) {
            Vec v = shoulders.minus(ankles);
            double scale = (ANKLE_LINE - SHOULDER_LINE) * OUT_HEIGHT / v.length();
            // Turn v to point straight up: (0, -1) in image coordinates.
            double angle = Math.atan2(-1, 0) - Math.atan2(v.y(), v.x());
            double cos = Math.cos(angle) * scale;
            double sin = Math.sin(angle) * scale;
            // x' = cos·x − sin·y + c, y' = sin·x + cos·y + f
            double fy = ANKLE_LINE * OUT_HEIGHT - (sin * ankles.x() + cos * ankles.y());
            double hipX = cos * hips.x() - sin * hips.y();
            double cx = OUT_WIDTH / 2.0 - hipX;
            return new Transform(cos, -sin, cx, sin, cos, fy);
        }

        double scale() {
            return Math.hypot(a, d);
        }

        Vec apply(Vec p) {
            return new Vec(a * p.x() + b * p.y() + c, d * p.x() + e * p.y() + f);
        }

        /** From the image back to the photo. */
        Vec invert(double x, double y) {
            double det = a * e - b * d;
            double dx = x - c;
            double dy = y - f;
            return new Vec((e * dx - b * dy) / det, (-d * dx + a * dy) / det);
        }
    }

    private static byte[] render(
            float[] grey, int width, int height, Outline mask, Transform transform, double neckCut, double blurSigma) {
        int w = OUT_WIDTH;
        int h = OUT_HEIGHT;
        float[] lum = new float[w * h];
        float[] alpha = new float[w * h];
        double[] offsets = {0.25, 0.75};
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double l = 0, a = 0;
                for (double oy : offsets) {
                    for (double ox : offsets) {
                        Vec s = transform.invert(x + ox, y + oy);
                        // Tightened, so the edge carries no fringe of background.
                        double m = smoothstep(0.3, 0.7, mask.at(s.x(), s.y()));
                        a += m;
                        l += m * sampleGrey(grey, width, height, s.x() - 0.5, s.y() - 0.5);
                    }
                }
                // Everything above the neck goes, with a short feather (FR-PHOTO-04).
                double keep = Math.clamp((y + 0.5 - neckCut) / 3 + 0.5, 0, 1);
                int o = y * w + x;
                alpha[o] = (float) (a / 4 * keep);
                lum[o] = a > 0 ? (float) (l / a) : 0;
            }
        }
        blurInside(lum, alpha, w, h, blurSigma);
        normaliseExposure(lum, alpha);

        ComponentColorModel model = new ComponentColorModel(
                ColorSpace.getInstance(ColorSpace.CS_GRAY),
                new int[] {8, 8},
                true,
                false,
                Transparency.TRANSLUCENT,
                DataBuffer.TYPE_BYTE);
        WritableRaster raster = model.createCompatibleWritableRaster(w, h);
        int[] pixel = new int[2];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int o = y * w + x;
                int a = (int) Math.round(Math.clamp(alpha[o], 0, 1) * 255);
                pixel[0] = a == 0 ? 0 : (int) Math.round(Math.clamp(lum[o], 0, 1) * 255);
                pixel[1] = a;
                raster.setPixel(x, y, pixel);
            }
        }
        BufferedImage image = new BufferedImage(model, raster, false, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024);
        try {
            if (!ImageIO.write(image, "png", out)) {
                throw new IllegalStateException("No PNG writer");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Can't encode the processed image", e);
        }
        return out.toByteArray();
    }

    private static double sampleGrey(float[] grey, int width, int height, double x, double y) {
        x = Math.clamp(x, 0, width - 1.001);
        y = Math.clamp(y, 0, height - 1.001);
        int i = (int) x;
        int j = (int) y;
        double fx = x - i;
        double fy = y - j;
        int o = j * width + i;
        int right = i + 1 < width ? 1 : 0;
        int down = j + 1 < height ? width : 0;
        return grey[o] * (1 - fx) * (1 - fy)
                + grey[o + right] * fx * (1 - fy)
                + grey[o + down] * (1 - fx) * fy
                + grey[o + down + right] * fx * fy;
    }

    /** Luma from sRGB, 0 to 1. */
    private static float[] grey(int[] argb) {
        float[] out = new float[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int c = argb[i];
            out[i] = (float) ((0.299 * ((c >> 16) & 0xff) + 0.587 * ((c >> 8) & 0xff) + 0.114 * (c & 0xff)) / 255);
        }
        return out;
    }

    /**
     * Softens detail smaller than about {@link #DETAIL_MM} with a Gaussian blur that only averages the
     * body with itself, so the background never bleeds in at the edges.
     */
    static void blurInside(float[] lum, float[] alpha, int w, int h, double sigma) {
        if (sigma < 0.3) {
            return;
        }
        int radius = (int) Math.ceil(sigma * 3);
        double[] kernel = new double[radius * 2 + 1];
        for (int i = -radius; i <= radius; i++) {
            kernel[i + radius] = Math.exp(-(i * i) / (2 * sigma * sigma));
        }
        float[] weighted = new float[lum.length];
        for (int i = 0; i < lum.length; i++) {
            weighted[i] = lum[i] * alpha[i];
        }
        float[] wa = convolve(convolve(weighted, w, h, kernel, true), w, h, kernel, false);
        float[] aa = convolve(convolve(alpha, w, h, kernel, true), w, h, kernel, false);
        for (int i = 0; i < lum.length; i++) {
            if (aa[i] > 1e-4f) {
                lum[i] = wa[i] / aa[i];
            }
        }
    }

    private static float[] convolve(float[] in, int w, int h, double[] kernel, boolean horizontal) {
        float[] out = new float[in.length];
        int radius = kernel.length / 2;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double sum = 0;
                for (int k = -radius; k <= radius; k++) {
                    int xx = horizontal ? x + k : x;
                    int yy = horizontal ? y : y + k;
                    if (xx < 0 || yy < 0 || xx >= w || yy >= h) {
                        continue;
                    }
                    sum += kernel[k + radius] * in[yy * w + xx];
                }
                out[y * w + x] = (float) sum;
            }
        }
        return out;
    }

    /**
     * Sets the body's brightness and contrast to the same level in every image, so differences in
     * light between photos don't read as differences in tone.
     */
    static void normaliseExposure(float[] lum, float[] alpha) {
        double sum = 0, sumSq = 0, n = 0;
        for (int i = 0; i < lum.length; i++) {
            if (alpha[i] > 0.5f) {
                sum += lum[i];
                sumSq += (double) lum[i] * lum[i];
                n++;
            }
        }
        if (n < 100) {
            return;
        }
        double mean = sum / n;
        double sd = Math.sqrt(Math.max(sumSq / n - mean * mean, 1e-6));
        for (int i = 0; i < lum.length; i++) {
            lum[i] = (float) Math.clamp(0.5 + 0.16 * (lum[i] - mean) / sd, 0.04, 0.96);
        }
    }

    // --- Small helpers ---

    record Vec(double x, double y) {
        Vec plus(Vec o) {
            return new Vec(x + o.x, y + o.y);
        }

        Vec minus(Vec o) {
            return new Vec(x - o.x, y - o.y);
        }

        Vec times(double k) {
            return new Vec(x * k, y * k);
        }

        double dot(Vec o) {
            return x * o.x + y * o.y;
        }

        double length() {
            return Math.hypot(x, y);
        }

        Vec unit() {
            double l = length();
            return new Vec(x / l, y / l);
        }

        /** A quarter turn. */
        Vec perpendicular() {
            return new Vec(-y, x);
        }
    }

    private static Vec pt(double[][] p, int i) {
        return new Vec(p[i][0], p[i][1]);
    }

    private static Vec mid(double[][] p, int i, int j) {
        return new Vec((p[i][0] + p[j][0]) / 2, (p[i][1] + p[j][1]) / 2);
    }

    static double smoothstep(double from, double to, double x) {
        double t = Math.clamp((x - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    static double sigmoid(double x) {
        return 1 / (1 + Math.exp(-x));
    }

    static double round(double value, int places) {
        double k = Math.pow(10, places);
        return Math.round(value * k) / k;
    }
}
