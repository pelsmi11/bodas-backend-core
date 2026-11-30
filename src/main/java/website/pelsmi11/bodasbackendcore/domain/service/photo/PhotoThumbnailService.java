package website.pelsmi11.bodasbackendcore.domain.service.photo;

import net.coobird.thumbnailator.Thumbnails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Generates the display-size JPEG the live wall serves instead of the (multi-MB) original.
 * Best effort: any failure leaves the thumbnail empty and the feed falls back to the original.
 */
@Service
public class PhotoThumbnailService {

    private static final Logger log = LoggerFactory.getLogger(PhotoThumbnailService.class);

    static final int MAX_EDGE = 1080;
    static final float JPEG_QUALITY = 0.8f;
    /** Refuse to decode images above this many pixels (decompression-bomb guard). */
    static final long MAX_PIXELS = 50_000_000L;
    static final String THUMBNAIL_PREFIX = "thumbnails/";

    private final S3Client s3Client;
    private final String bucketName;

    public PhotoThumbnailService(S3Client s3Client, @Value("${app.s3.bucket-name}") String bucketName) {
        this.s3Client = s3Client;
        this.bucketName = bucketName;
    }

    /** Creates and stores the thumbnail once; idempotent and never throws. */
    public void ensureThumbnail(Photo photo) {
        if (photo.getThumbnailS3Key() != null) {
            return;
        }
        try {
            byte[] original = s3Client.getObjectAsBytes(request -> request
                    .bucket(bucketName)
                    .key(photo.getS3Key())
            ).asByteArray();
            Thumbnail thumbnail = render(original, MAX_PIXELS);
            String key = thumbnailKey(photo.getS3Key());
            s3Client.putObject(request -> request
                            .bucket(bucketName)
                            .key(key)
                            .contentType("image/jpeg")
                            .cacheControl("private, max-age=31536000, immutable"),
                    RequestBody.fromBytes(thumbnail.jpeg()));
            photo.setThumbnailS3Key(key);
            photo.setThumbnailWidth(thumbnail.width());
            photo.setThumbnailHeight(thumbnail.height());
        } catch (IOException | RuntimeException exception) {
            log.warn("Thumbnail generation failed for photo {}; the original will be served: {}",
                    photo.getId(), exception.toString());
        }
    }

    /** {@code uploads/a/b/name_x.png} becomes {@code thumbnails/uploads/a/b/name_x.jpg}. */
    static String thumbnailKey(String s3Key) {
        int slash = s3Key.lastIndexOf('/');
        int dot = s3Key.lastIndexOf('.');
        String base = dot > slash ? s3Key.substring(0, dot) : s3Key;
        return THUMBNAIL_PREFIX + base + ".jpg";
    }

    static Thumbnail render(byte[] original, long maxPixels) throws IOException {
        assertDecodable(original, maxPixels);

        // scale(1.0) decodes and applies the EXIF orientation phones write instead of rotating pixels.
        BufferedImage oriented = Thumbnails.of(new ByteArrayInputStream(original)).scale(1.0).asBufferedImage();
        BufferedImage scaled = Math.max(oriented.getWidth(), oriented.getHeight()) > MAX_EDGE
                ? Thumbnails.of(oriented).size(MAX_EDGE, MAX_EDGE).asBufferedImage()
                : oriented;

        // JPEG has no alpha: flatten transparent PNG/WebP onto white instead of black.
        BufferedImage rgb = new BufferedImage(scaled.getWidth(), scaled.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            graphics.drawImage(scaled, 0, 0, null);
        } finally {
            graphics.dispose();
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thumbnails.of(rgb).scale(1.0).outputFormat("jpg").outputQuality(JPEG_QUALITY).toOutputStream(out);
        return new Thumbnail(out.toByteArray(), rgb.getWidth(), rgb.getHeight());
    }

    /** Reads only the header to reject unsupported formats and oversized images before decoding. */
    private static void assertDecodable(byte[] original, long maxPixels) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
            Iterator<ImageReader> readers = input == null ? null : ImageIO.getImageReaders(input);
            if (readers == null || !readers.hasNext()) {
                throw new IOException("Unsupported image format");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > maxPixels) {
                    throw new IOException("Image too large to thumbnail: " + pixels + " pixels");
                }
            } finally {
                reader.dispose();
            }
        }
    }

    record Thumbnail(byte[] jpeg, int width, int height) {
    }
}
