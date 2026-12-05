package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoProblem;
import app.relentless.common.crypto.KeyUnlock;
import app.relentless.common.web.Problems;
import jakarta.annotation.PreDestroy;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Decodes and processes body photos in memory, one at a time on one thread (FR-PHOTO-03 to
 * FR-PHOTO-06), and says what makes a photo less certain. The original is zeroed whatever happens.
 */
@Component
class BodyPhotoEngine {

    static final int MAX_BYTES = 10 * 1024 * 1024;

    /** A small file can claim a huge picture; refuse to decode one bigger than any phone takes. */
    static final long MAX_SOURCE_PIXELS = 120_000_000L;

    /** Photos are shrunk to this on their long edge before processing. */
    static final int MAX_EDGE = 2400;

    /**
     * Legs against torso change by more than this share when the camera is at another height, which
     * stretches or squashes the body and makes figures disagree.
     */
    static final double CAMERA_HEIGHT_CHANGE = 0.05;

    /**
     * One photo at a time: the model and a full-size photo take real memory on a small server. A
     * photo waits up to 60 seconds for the one before it.
     */
    private final Semaphore processing = new Semaphore(1);

    /** The one thread photos are processed on (see {@link #process}). */
    private final ExecutorService processor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("body-photo-processing").daemon(true).factory());

    private final PoseModels models;

    BodyPhotoEngine(PoseModels models) {
        this.models = models;
    }

    /**
     * Decodes and processes a photo on the one processing thread, one photo at a time, and zeroes the
     * original. The pose model and the codecs allocate outside the Java heap, and the C library keeps a
     * separate pool for each thread that has used it, so processing on one thread keeps one pool,
     * and what it freed is handed back after each photo (1 Dec 2026: a batch of gallery photos
     * pushed the 1 GiB server over its limit).
     */
    BodyPhotoProcessor.Result process(byte[] bytes, BodyPose pose, Double heightMm, Double ownTorsoShare) {
        try {
            if (!processing.tryAcquire(60, TimeUnit.SECONDS)) {
                Arrays.fill(bytes, (byte) 0);
                throw Problems.of(
                        HttpStatus.SERVICE_UNAVAILABLE, "Busy processing another photo. Try again in a moment.");
            }
        } catch (InterruptedException e) {
            Arrays.fill(bytes, (byte) 0);
            Thread.currentThread().interrupt();
            throw Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted. Try again.");
        }
        try {
            return processor
                    .submit(KeyUnlock.carry(() -> processNow(bytes, pose, heightMm, ownTorsoShare)))
                    .get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted. Try again.");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            if (e.getCause() instanceof Error cause) {
                throw cause;
            }
            throw new IllegalStateException("Processing a body photo failed", e.getCause());
        } finally {
            Arrays.fill(bytes, (byte) 0);
            processing.release();
        }
    }

    private BodyPhotoProcessor.Result processNow(byte[] bytes, BodyPose pose, Double heightMm, Double ownTorsoShare) {
        int[] argb = null;
        try {
            int[] size = new int[2];
            argb = decode(bytes, size);
            Arrays.fill(bytes, (byte) 0);
            try (PoseLandmarker landmarker = models.open()) {
                return new BodyPhotoProcessor(landmarker)
                        .process(argb, size[0], size[1], pose, heightMm, ownTorsoShare);
            }
        } catch (BodyPhotoProcessor.Unusable e) {
            ErrorProblem problem = new ErrorProblem(e.reason(), e.getMessage());
            throw problem.exception();
        } finally {
            Arrays.fill(bytes, (byte) 0);
            if (argb != null) {
                Arrays.fill(argb, 0);
            }
            NativeHeap.trim();
        }
    }

    @PreDestroy
    void stopProcessing() {
        processor.shutdownNow();
    }

    /** A refusal the app can explain: {@code reason} says what to fix. */
    private record ErrorProblem(String reason, String message) {
        org.springframework.web.ErrorResponseException exception() {
            org.springframework.web.ErrorResponseException e = Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, message);
            e.getBody().setProperty("reason", reason);
            return e;
        }
    }

    /** Decodes a JPEG or PNG into pixels, shrunk to {@link #MAX_EDGE}. */
    static int[] decode(byte[] bytes, int[] size) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw Problems.badRequest("A photo must be under 10 MB.");
        }
        BufferedImage image;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw Problems.badRequest("That isn't a photo we can read. Send a JPEG or PNG.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_SOURCE_PIXELS) {
                    throw Problems.badRequest("That photo is too large.");
                }
                image = reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw Problems.badRequest("That photo couldn't be read.");
        }
        int w = image.getWidth();
        int h = image.getHeight();
        int longEdge = Math.max(w, h);
        if (longEdge > MAX_EDGE) {
            double k = (double) MAX_EDGE / longEdge;
            int nw = Math.max(1, (int) Math.round(w * k));
            int nh = Math.max(1, (int) Math.round(h * k));
            BufferedImage scaled = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = scaled.createGraphics();
            try {
                g.drawImage(image.getScaledInstance(nw, nh, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
            } finally {
                g.dispose();
            }
            image.flush();
            image = scaled;
            w = nw;
            h = nh;
        }
        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        image.flush();
        size[0] = w;
        size[1] = h;
        return argb;
    }

    /** What processing found that makes the photo less certain, as advice beside it. */
    static List<BodyPhotoProblem> advice(BodyPhotoProcessor.Result result) {
        List<BodyPhotoProblem> out = new ArrayList<>();
        for (BodyPhotoProcessor.Advice a : result.advice()) {
            out.add(new BodyPhotoProblem(a.code(), a.text()));
        }
        return out;
    }

    /** Advice when the camera looks higher or lower than for the last photo of the pose. */
    static Optional<BodyPhotoProblem> cameraHeight(BodyFigures earlier, BodyFigures later) {
        Double before = earlier == null ? null : earlier.legs();
        Double after = later.legs();
        if (before == null || after == null || before <= 0) {
            return Optional.empty();
        }
        double change = after / before - 1;
        if (Math.abs(change) <= CAMERA_HEIGHT_CHANGE) {
            return Optional.empty();
        }
        return Optional.of(new BodyPhotoProblem(
                "CAMERA_HEIGHT",
                "The camera looks " + (change > 0 ? "lower" : "higher")
                        + " than last time. Keep it at the same height, about your waist."));
    }
}
