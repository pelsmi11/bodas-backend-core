package website.pelsmi11.bodasbackendcore.domain.dto;

/**
 * Lightweight payload used by event feed endpoints and live stream updates.
 * {@code width}/{@code height} describe {@code imageUrl} when known (thumbnails), otherwise null.
 */
public record PhotoFeedDto(
        String photoId,
        String imageUrl,
        String uploadedAt,
        Integer width,
        Integer height
) {
    public PhotoFeedDto(String photoId, String imageUrl, String uploadedAt) {
        this(photoId, imageUrl, uploadedAt, null, null);
    }
}
