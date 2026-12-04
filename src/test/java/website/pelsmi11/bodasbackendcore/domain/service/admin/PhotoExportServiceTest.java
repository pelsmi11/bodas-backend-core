package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import website.pelsmi11.bodasbackendcore.TestDataFactory;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PhotoExportServiceTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final EventRepository events = mock(EventRepository.class);
    private final PhotoRepository photos = mock(PhotoRepository.class);
    private final S3Client s3 = mock(S3Client.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final PhotoExportService service = new PhotoExportService(redis, events, photos, s3, audit, "bucket");

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
    }

    private static ResponseInputStream<GetObjectResponse> body(String text) {
        return new ResponseInputStream<>(GetObjectResponse.builder().build(),
                AbortableInputStream.create(new ByteArrayInputStream(text.getBytes())));
    }

    @Test
    void ticket_isUnguessableAndShortLived() {
        when(events.findById(1)).thenReturn(Optional.of(TestDataFactory.event()));

        String ticket = service.createTicket("me", 1).ticket();

        assertThat(ticket).hasSize(64);
        verify(values).set("photo-export:" + ticket, "1", Duration.ofMinutes(1));
        verify(audit).record("me", AdminAction.PHOTOS_EXPORTED, 1, "Boda Test");
    }

    @Test
    void redeem_consumesTicketAndRefusesUnknown() {
        when(values.getAndDelete("photo-export:t")).thenReturn("1", (String) null);
        when(photos.findS3Keys(1, ModerationStatus.APPROVED)).thenReturn(List.of("k"));

        assertThat(service.redeem("t")).containsExactly("k");
        assertThatThrownBy(() -> service.redeem("t")).isInstanceOf(CustomErrorException.class);
    }

    @Test
    void zip_containsPhotosAndListsMissingOnes() throws Exception {
        when(s3.getObject(any(Consumer.class)))
                .thenReturn(body("one"))
                .thenThrow(NoSuchKeyException.builder().build());
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        service.writeZip(List.of("uploads/e/g/a.jpg", "uploads/e/g/b.jpg"), output);

        List<String> names = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                names.add(entry.getName() + "=" + new String(zip.readAllBytes()).trim());
            }
        }
        assertThat(names).containsExactly("0001_a.jpg=one", "fotos-faltantes.txt=b.jpg");
    }

    @Test
    void zip_storageFailure_neverLooksComplete() {
        when(s3.getObject(any(Consumer.class)))
                .thenReturn(body("one"))
                .thenThrow(new IllegalStateException("s3 down"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        assertThatThrownBy(() -> service.writeZip(List.of("a/a.jpg", "a/b.jpg"), output))
                .isInstanceOf(IllegalStateException.class);
        assertThat(new String(output.toByteArray(), java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("PK\u0005\u0006");
    }
}
