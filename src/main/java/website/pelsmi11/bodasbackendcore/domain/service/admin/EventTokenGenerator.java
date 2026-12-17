package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.springframework.stereotype.Component;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Generates Meet-style event codes (abc-defg-hij) that are easy to read aloud and type.
 * Lowercase letters only: no O/0, l/I or case mix-ups.
 */
@Component
public class EventTokenGenerator {

    private static final int[] GROUPS = {3, 4, 3};
    private static final int MAX_ATTEMPTS = 10;
    private static final char[] ALPHABET =
"abcdefghijklmnopqrstuvwxyz".toCharArray();

    private final SecureRandom random = new SecureRandom();
    private final EventRepository eventRepository;

    public EventTokenGenerator(EventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    /**
     * Reads a Meet-style code typed any way ("ABC DEFG HIJ", "abcdefghij") as "abc-defg-hij".
     * Anything else (older, case-sensitive codes) passes through trimmed.
     */
    public static String normalize(String input) {
        if (input == null) return null;
        String trimmed = input.trim();
        String letters = trimmed.replaceAll("[\\s-]", "");
        if (!letters.matches("[A-Za-z]{10}")) return trimmed;
        String code = letters.toLowerCase(Locale.ROOT);
        return code.substring(0, 3) + "-" + code.substring(3, 7) + "-" + code.substring(7);
    }

    /**
     * Generates a unique token, retrying on collision.
     */
    public String generateUniqueToken() {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String candidate = randomToken();
            if (!eventRepository.existsByToken(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not generate a unique token after " + MAX_ATTEMPTS + " attempts");
    }

    private String randomToken() {
        StringBuilder token = new StringBuilder();
        for (int group : GROUPS) {
            if (!token.isEmpty()) token.append('-');
            for (int i = 0; i < group; i++) {
                token.append(ALPHABET[random.nextInt(ALPHABET.length)]);
            }
        }
        return token.toString();
    }
}
