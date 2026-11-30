package website.pelsmi11.bodasbackendcore.domain.service.photo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import website.pelsmi11.bodasbackendcore.TestDataFactory;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PhotoThumbnailServiceTest {

    private static final String BUCKET = "photos-bucket";

    @Mock
    private S3Client s3Client;

    private PhotoThumbnailService service;

    @BeforeEach
    void setUp() {
        service = new PhotoThumbnailService(s3Client, BUCKET);
    }

    private static byte[] image(int width, int height, String format, int type) throws IOException {
        BufferedImage img = new BufferedImage(width, height, type);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(200, 120, 180, 255));
        g.fillRect(0, 0, width / 2, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private void stubOriginal(byte[] bytes) {
        when(s3Client.getObjectAsBytes(any(Consumer.class)))
                .thenReturn(ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), bytes));
    }

    @Test
    void thumbnailKey_replacesExtensionUnderThumbnailPrefix() {
        assertThat(PhotoThumbnailService.thumbnailKey("uploads/ev/guest/photo_ab12.png"))
                .isEqualTo("thumbnails/uploads/ev/guest/photo_ab12.jpg");
        assertThat(PhotoThumbnailService.thumbnailKey("uploads/ev.d/guest/noext"))
                .isEqualTo("thumbnails/uploads/ev.d/guest/noext.jpg");
    }

    @Test
    void render_downscalesLargeImagesToMaxEdgeKeepingAspectRatio() throws IOException {
        PhotoThumbnailService.Thumbnail t =
                PhotoThumbnailService.render(image(3000, 2000, "jpg", BufferedImage.TYPE_INT_RGB), Long.MAX_VALUE);

        assertThat(t.width()).isEqualTo(1080);
        assertThat(t.height()).isEqualTo(720);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(t.jpeg()));
        assertThat(decoded.getWidth()).isEqualTo(1080);
    }

    /** Inserts a minimal EXIF APP1 segment (big-endian TIFF, one Orientation tag) right after SOI. */
    private static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        byte[] app1 = {
                (byte) 0xFF, (byte) 0xE1, 0x00, 0x22,                 // APP1, length 34
                'E', 'x', 'i', 'f', 0x00, 0x00,                       // Exif header
                'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,         // TIFF header, IFD0 at 8
                0x00, 0x01,                                           // 1 entry
                0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01,       // Orientation, SHORT, count 1
                0x00, (byte) orientation, 0x00, 0x00,                 // value
                0x00, 0x00, 0x00, 0x00                                // no next IFD
        };
        byte[] out = new byte[jpeg.length + app1.length];
        System.arraycopy(jpeg, 0, out, 0, 2);                        // SOI
        System.arraycopy(app1, 0, out, 2, app1.length);
        System.arraycopy(jpeg, 2, out, 2 + app1.length, jpeg.length - 2);
        return out;
    }

    @Test
    void render_appliesExifOrientationFromPhoneCameras() throws IOException {
        // 400x200 landscape pixels whose left half is coloured, tagged "rotate 90° CW" (Orientation=6),
        // the way phones store portrait shots.
        byte[] portraitShot = withExifOrientation(image(400, 200, "jpg", BufferedImage.TYPE_INT_RGB), 6);

        PhotoThumbnailService.Thumbnail t = PhotoThumbnailService.render(portraitShot, Long.MAX_VALUE);

        assertThat(t.width()).isEqualTo(200);
        assertThat(t.height()).isEqualTo(400);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(t.jpeg()));
        assertThat(decoded.getWidth()).isEqualTo(200);
        // After a clockwise turn the coloured left half ends up on top.
        Color top = new Color(decoded.getRGB(100, 50));
        Color bottom = new Color(decoded.getRGB(100, 350));
        assertThat(top.getRed()).isGreaterThan(150);
        assertThat(bottom.getRed()).isLessThan(60);
    }

    @Test
    void render_neverUpscalesSmallImagesAndFlattensAlpha() throws IOException {
        PhotoThumbnailService.Thumbnail t =
                PhotoThumbnailService.render(image(400, 300, "png", BufferedImage.TYPE_INT_ARGB), Long.MAX_VALUE);

        assertThat(t.width()).isEqualTo(400);
        assertThat(t.height()).isEqualTo(300);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(t.jpeg()));
        // The transparent right half must become white, not black.
        Color corner = new Color(decoded.getRGB(399, 0));
        assertThat(corner.getRed()).isGreaterThan(240);
    }

    @Test
    void render_rejectsImagesAbovePixelLimitBeforeDecoding() {
        assertThatThrownBy(() ->
                PhotoThumbnailService.render(image(200, 200, "png", BufferedImage.TYPE_INT_RGB), 1_000))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("too large");
    }

    @Test
    void render_rejectsUnknownFormats() {
        assertThatThrownBy(() -> PhotoThumbnailService.render("not an image".getBytes(), Long.MAX_VALUE))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported");
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureThumbnail_uploadsJpegAndStoresKeyAndSize() throws IOException {
        Photo photo = TestDataFactory.photo();
        stubOriginal(image(2000, 1500, "jpg", BufferedImage.TYPE_INT_RGB));

        service.ensureThumbnail(photo);

        ArgumentCaptor<Consumer<PutObjectRequest.Builder>> request = ArgumentCaptor.forClass(Consumer.class);
        verify(s3Client).putObject(request.capture(), any(RequestBody.class));
        PutObjectRequest.Builder builder = PutObjectRequest.builder();
        request.getValue().accept(builder);
        PutObjectRequest put = builder.build();
        assertThat(put.bucket()).isEqualTo(BUCKET);
        assertThat(put.key()).isEqualTo(PhotoThumbnailService.thumbnailKey(photo.getS3Key()));
        assertThat(put.contentType()).isEqualTo("image/jpeg");

        assertThat(photo.getThumbnailS3Key()).isEqualTo(put.key());
        assertThat(photo.getThumbnailWidth()).isEqualTo(1080);
        assertThat(photo.getThumbnailHeight()).isEqualTo(810);
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureThumbnail_readsTheOriginalFromConfiguredBucket() throws IOException {
        Photo photo = TestDataFactory.photo();
        stubOriginal(image(100, 100, "png", BufferedImage.TYPE_INT_RGB));

        service.ensureThumbnail(photo);

        ArgumentCaptor<Consumer<GetObjectRequest.Builder>> request = ArgumentCaptor.forClass(Consumer.class);
        verify(s3Client).getObjectAsBytes(request.capture());
        GetObjectRequest.Builder builder = GetObjectRequest.builder();
        request.getValue().accept(builder);
        assertThat(builder.build().key()).isEqualTo(photo.getS3Key());
        assertThat(builder.build().bucket()).isEqualTo(BUCKET);
    }

    @Test
    void ensureThumbnail_isIdempotent() {
        Photo photo = TestDataFactory.photo();
        photo.setThumbnailS3Key("thumbnails/existing.jpg");

        service.ensureThumbnail(photo);

        verifyNoInteractions(s3Client);
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureThumbnail_swallowsFailuresAndLeavesOriginalAsFallback() {
        Photo photo = TestDataFactory.photo();
        when(s3Client.getObjectAsBytes(any(Consumer.class)))
                .thenThrow(S3Exception.builder().message("boom").build());

        service.ensureThumbnail(photo);

        assertThat(photo.getThumbnailS3Key()).isNull();
        verify(s3Client, never()).putObject(any(Consumer.class), any(RequestBody.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureThumbnail_skipsUndecodableUploads() {
        Photo photo = TestDataFactory.photo();
        stubOriginal("not an image".getBytes());

        service.ensureThumbnail(photo);

        assertThat(photo.getThumbnailS3Key()).isNull();
        verify(s3Client, never()).putObject(any(Consumer.class), any(RequestBody.class));
    }
}
