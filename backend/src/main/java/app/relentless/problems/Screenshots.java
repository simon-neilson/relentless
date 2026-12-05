package app.relentless.problems;

import app.relentless.common.web.Problems;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.jspecify.annotations.Nullable;

/**
 * Cleans a Something's off screenshot before it's kept (FR-ADM-16): decoded, shrunk to at most
 * {@link #MAX_EDGE} on its long edge and written again as a JPEG, which drops any metadata the app
 * sent with it. Nothing here logs or keeps the picture.
 */
final class Screenshots {

    /** Sharp enough to read a phone screen or most of a laptop's, small enough to keep. */
    static final int MAX_EDGE = 1600;

    /** The most an app may send. */
    static final int MAX_BYTES = 8 * 1024 * 1024;

    /** A small file can claim a huge picture; decoding one would run the server out of memory. */
    static final long MAX_SOURCE_PIXELS = 40_000_000L;

    private static final float QUALITY = 0.82f;

    private Screenshots() {}

    /** @return the picture as a JPEG with nothing but its pixels */
    static byte[] clean(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw Problems.badRequest("A screenshot must be under 8 MB.");
        }
        BufferedImage image;
        try {
            image = decode(bytes);
        } catch (IOException e) {
            image = null;
        }
        if (image == null) {
            throw Problems.badRequest("Send the screenshot as a PNG or JPEG.");
        }
        return jpeg(shrink(image));
    }

    private static @Nullable BufferedImage decode(byte[] bytes) throws IOException {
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
                    throw Problems.badRequest("That screenshot is too big.");
                }
                ImageReadParam param = reader.getDefaultReadParam();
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
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), param);
            stream.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't encode a screenshot", e);
        } finally {
            writer.dispose();
        }
    }
}
