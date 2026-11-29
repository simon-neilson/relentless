package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

class PhotoStoreTest {

    private final PhotoStore store = new PhotoStore();
    private final UUID userId = UUID.randomUUID();

    @Test
    void aBigPhotoIsShrunkToTheLongEdgeLimit() throws IOException {
        UUID id = store.put(userId, png(4000, 3000));

        BufferedImage kept = decode(store.get(userId, id).orElseThrow().base64Jpeg());
        assertThat(Math.max(kept.getWidth(), kept.getHeight())).isEqualTo(PhotoStore.MAX_EDGE);
        assertThat(kept.getWidth()).isGreaterThan(kept.getHeight());
    }

    @Test
    void aSmallPhotoKeepsItsSize() throws IOException {
        UUID id = store.put(userId, png(640, 480));

        BufferedImage kept = decode(store.get(userId, id).orElseThrow().base64Jpeg());
        assertThat(kept.getWidth()).isEqualTo(640);
        assertThat(kept.getHeight()).isEqualTo(480);
    }

    /** A few bytes can claim a picture that would take gigabytes to decode. */
    @Test
    void aFileClaimingAHugePictureIsRefusedBeforeDecoding() {
        byte[] claimsHuge = pngHeaderOnly(100_000, 100_000);

        assertThatThrownBy(() -> store.put(userId, claimsHuge))
                .isInstanceOfSatisfying(ErrorResponseException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getBody().getDetail()).contains("too big");
                });
    }

    @Test
    void somethingThatIsNotAnImageIsRefused() {
        assertThatThrownBy(() -> store.put(userId, "not a photo".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOfSatisfying(
                        ErrorResponseException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void anotherUserCantFetchThePhoto() throws IOException {
        UUID id = store.put(userId, png(10, 10));

        assertThat(store.get(UUID.randomUUID(), id)).isEmpty();
    }

    private static byte[] png(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static BufferedImage decode(String base64Jpeg) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(base64Jpeg)));
    }

    /** The PNG signature and a valid IHDR chunk, and no pixel data. */
    private static byte[] pngHeaderOnly(int width, int height) {
        ByteBuffer ihdr = ByteBuffer.allocate(4 + 13);
        ihdr.put("IHDR".getBytes(StandardCharsets.US_ASCII));
        ihdr.putInt(width).putInt(height);
        ihdr.put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        CRC32 crc = new CRC32();
        crc.update(ihdr.array());

        ByteBuffer png = ByteBuffer.allocate(8 + 4 + 17 + 4);
        png.put(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        png.putInt(13);
        png.put(ihdr.array());
        png.putInt((int) crc.getValue());
        return png.array();
    }
}
