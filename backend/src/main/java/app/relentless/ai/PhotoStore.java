package app.relentless.ai;

import app.relentless.common.web.Problems;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.Iterator;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.stereotype.Component;

/**
 * Photos for the {@code photo} task (FR-FOOD-04), held in memory only while their conversation is
 * likely to need them, then forgotten (SPEC §9.2: processed in memory and discarded by default).
 *
 * <p>Each photo is decoded and re-encoded as a JPEG no larger than {@link #MAX_EDGE} on its long
 * edge. That drops location and every other piece of metadata, even if the phone didn't, and keeps
 * requests small. The stored conversation holds only a placeholder for each photo.
 */
// Photos are never stored, whatever photos.retention says. Keeping them for 30 days or for good
// needs Cloud Storage and a bucket lifecycle rule (docs/history/integration-pass.md, Deferred).
@Component
public class PhotoStore {

    static final int MAX_EDGE = 1568;
    static final int MAX_BYTES = 8 * 1024 * 1024;
    static final int MAX_PHOTOS = 4;
    static final Duration KEEP = Duration.ofMinutes(30);
    /**
     * A small file can claim a huge picture, and decoding it in full would run the server out of
     * memory. Larger than any phone camera's photos.
     */
    static final long MAX_SOURCE_PIXELS = 250_000_000L;

    private final Cache<UUID, Photo> photos =
            Caffeine.newBuilder().expireAfterAccess(KEEP).maximumSize(200).build();

    /** A photo ready to send: a JPEG with no metadata. */
    public record Photo(UUID id, UUID userId, String base64Jpeg) {}

    /** Checks, cleans and keeps a photo for a while; returns its id. */
    public UUID put(UUID userId, byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw Problems.badRequest("Each photo must be under 8 MB.");
        }
        BufferedImage image;
        try {
            image = decode(bytes);
        } catch (IOException e) {
            image = null;
        }
        if (image == null) {
            throw Problems.badRequest("Send photos as JPEG or PNG.");
        }
        UUID id = UUID.randomUUID();
        photos.put(id, new Photo(id, userId, Base64.getEncoder().encodeToString(jpeg(shrink(image)))));
        return id;
    }

    /** The photo, if it's still held and belongs to this user. */
    public Optional<Photo> get(UUID userId, UUID id) {
        return Optional.ofNullable(photos.getIfPresent(id))
                .filter(p -> p.userId().equals(userId));
    }

    static String placeholder(UUID id) {
        return "[[photo:" + id + "]]";
    }

    static Optional<UUID> fromPlaceholder(String text) {
        if (text.startsWith("[[photo:") && text.endsWith("]]")) {
            try {
                return Optional.of(UUID.fromString(text.substring(8, text.length() - 2)));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Reads the picture's size before decoding it, and decodes a big one at a fraction of its
     * resolution, so memory stays bounded whatever the file claims.
     *
     * @return null if it isn't an image Java can read
     * @throws org.springframework.web.ErrorResponseException if it claims more than {@link
     *     #MAX_SOURCE_PIXELS}
     */
    private static BufferedImage decode(byte[] bytes) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (in == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long width = reader.getWidth(0);
                long height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width * height > MAX_SOURCE_PIXELS) {
                    throw Problems.badRequest("That photo is too big. Send one from the phone's camera.");
                }
                ImageReadParam param = reader.getDefaultReadParam();
                // Keep at least twice MAX_EDGE on the long edge; shrink() does the rest smoothly.
                int step = (int) Math.max(1, Math.max(width, height) / (2L * MAX_EDGE));
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage shrink(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        double scale = Math.min(1.0, (double) MAX_EDGE / Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * scale));
        int nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try {
            g.drawImage(scale < 1.0 ? image.getScaledInstance(nw, nh, Image.SCALE_SMOOTH) : image, 0, 0, nw, nh, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static byte[] jpeg(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "jpg", out)) {
                throw new IllegalStateException("No JPEG writer");
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't encode a photo", e);
        }
    }
}
