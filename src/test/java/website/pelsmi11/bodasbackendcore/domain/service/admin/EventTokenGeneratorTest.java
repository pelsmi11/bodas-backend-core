package website.pelsmi11.bodasbackendcore.domain.service.admin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import website.pelsmi11.bodasbackendcore.persistence.repository.EventRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventTokenGeneratorTest {

    @Mock
    private EventRepository eventRepository;

    @InjectMocks
    private EventTokenGenerator tokenGenerator;

    @Test
    void generateUniqueToken_noCollision_returnsMeetStyleCode() {
        when(eventRepository.existsByToken(anyString())).thenReturn(false);

        String token = tokenGenerator.generateUniqueToken();

        assertThat(token).matches("[a-z]{3}-[a-z]{4}-[a-z]{3}");
    }

    @Test
    void generateUniqueToken_collisionThenSuccess_retriesAndReturnsUnique() {
        when(eventRepository.existsByToken(anyString()))
                .thenReturn(true)
                .thenReturn(true)
                .thenReturn(false);

        String token = tokenGenerator.generateUniqueToken();

        assertThat(token).hasSize(12);
    }

    @Test
    void generateUniqueToken_allAttemptsCollide_throwsIllegalState() {
        when(eventRepository.existsByToken(anyString())).thenReturn(true);

        assertThatThrownBy(() -> tokenGenerator.generateUniqueToken())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unique token");
    }

    @Test
    void normalize_readsMeetStyleCodesTypedAnyWay() {
        assertThat(EventTokenGenerator.normalize("abc-defg-hij")).isEqualTo("abc-defg-hij");
        assertThat(EventTokenGenerator.normalize("ABC-DEFG-HIJ")).isEqualTo("abc-defg-hij");
        assertThat(EventTokenGenerator.normalize("abcdefghij")).isEqualTo("abc-defg-hij");
        assertThat(EventTokenGenerator.normalize(" abc defg hij ")).isEqualTo("abc-defg-hij");
    }

    @Test
    void normalize_keepsOlderCodesAsTyped() {
        assertThat(EventTokenGenerator.normalize("aZ3kQ9xT")).isEqualTo("aZ3kQ9xT");
        assertThat(EventTokenGenerator.normalize(" local-test ")).isEqualTo("local-test");
        assertThat(EventTokenGenerator.normalize("abcdefghijk")).isEqualTo("abcdefghijk");
        assertThat(EventTokenGenerator.normalize(null)).isNull();
    }

    private static String anyString() {
        return org.mockito.ArgumentMatchers.anyString();
    }
}
