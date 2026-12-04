package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import website.pelsmi11.bodasbackendcore.domain.dto.admin.ExportTicketDto;
import website.pelsmi11.bodasbackendcore.domain.exception.CustomErrorException;
import website.pelsmi11.bodasbackendcore.persistence.model.AdminAction;
import website.pelsmi11.bodasbackendcore.persistence.model.ModerationStatus;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;
import website.pelsmi11.bodasbackendcore.persistence.repository.PhotoRepository;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * ZIP of an event's approved originals. A plain browser download cannot send the JWT, so an
 * admin first gets a random ticket that is valid once and for one minute.
 */
@Service
public class PhotoExportService {

    private static final String KEY_PREFIX = "photo-export:";
    private static final Duration TICKET_TTL = Duration.ofMinutes(1);

    private final SecureRandom random = new SecureRandom();
    private final StringRedisTemplate redisTemplate;
    private final EventRepository eventRepository;
    private final PhotoRepository photoRepository;
    private final S3Client s3Client;
    private final AdminAuditService audit;
    private final String bucketName;

    public PhotoExportService(
            StringRedisTemplate redisTemplate,
            EventRepository eventRepository,
            PhotoRepository photoRepository,
            S3Client s3Client,
            AdminAuditService audit,
            @Value("${app.s3.bucket-name}") String bucketName
    ) {
        this.redisTemplate = redisTemplate;
        this.eventRepository = eventRepository;
        this.photoRepository = photoRepository;
        this.s3Client = s3Client;
        this.audit = audit;
        this.bucketName = bucketName;
    }

    @Transactional
    public ExportTicketDto createTicket(String adminSub, Integer eventId) {
        String eventName = eventRepository.findById(eventId)
                .orElseThrow(() -> CustomErrorException.handlerCustomError("Event not found", HttpStatus.NOT_FOUND))
                .getName();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = HexFormat.of().formatHex(bytes);
        audit.record(adminSub, AdminAction.PHOTOS_EXPORTED, eventId, eventName);
        redisTemplate.opsForValue().set(KEY_PREFIX + ticket, eventId.toString(), TICKET_TTL);
        return new ExportTicketDto(ticket);
    }

    /** Consumes the ticket and returns the S3 keys it grants. */
    public List<String> redeem(String ticket) {
        String eventId = redisTemplate.opsForValue().getAndDelete(KEY_PREFIX + ticket);
        if (eventId == null) {
            throw CustomErrorException.handlerCustomError("Download link expired", HttpStatus.NOT_FOUND);
        }
        return photoRepository.findS3Keys(Integer.valueOf(eventId), ModerationStatus.APPROVED);
    }

    public void writeZip(List<String> s3Keys, OutputStream output) throws IOException {
        // Deliberately not closed on failure: closing would turn a partial download into a valid ZIP.
        ZipOutputStream zip = new ZipOutputStream(output);
        zip.setLevel(Deflater.NO_COMPRESSION);
        StringBuilder missing = new StringBuilder();
        int index = 0;
        for (String key : s3Keys) {
            index++;
            String fileName = key.substring(key.lastIndexOf('/') + 1);
            try (InputStream photo = s3Client.getObject(request -> request.bucket(bucketName).key(key))) {
                zip.putNextEntry(new ZipEntry("%04d_%s".formatted(index, fileName)));
                photo.transferTo(zip);
                zip.closeEntry();
            } catch (NoSuchKeyException exception) {
                missing.append(fileName).append('\n');
            }
        }
        if (!missing.isEmpty()) {
            zip.putNextEntry(new ZipEntry("fotos-faltantes.txt"));
            zip.write(missing.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        zip.finish();
        zip.flush();
    }
}
