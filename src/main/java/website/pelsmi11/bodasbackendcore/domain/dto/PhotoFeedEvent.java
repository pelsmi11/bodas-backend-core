package website.pelsmi11.bodasbackendcore.domain.dto;

/**
 * Internal Redis payload. The S3 keys must never be returned by public endpoints.
 * {@code thumbnailS3Key} and its size are null when no thumbnail exists (the original is served).
 */
public record PhotoFeedEvent(
        String photoId,
        String s3Key,
        String uploadedAt,
        String thumbnailS3Key,
        Integer thumbnailWidth,
        Integer thumbnailHeight
) {
    public PhotoFeedEvent(String photoId, String s3Key, String uploadedAt) {
        this(photoId, s3Key, uploadedAt, null, null, null);
    }
}
