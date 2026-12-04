package website.pelsmi11.bodasbackendcore.domain.service.feed;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import website.pelsmi11.bodasbackendcore.TestDataFactory;
import website.pelsmi11.bodasbackendcore.persistence.model.Photo;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** Verifies the real Spring wiring: Redis is reached only after a successful commit. */
class PhotoFeedPublisherTransactionTest {

    private final Photo photo = TestDataFactory.photo();

    @Test
    void sendsOnlyAfterCommit() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var redis = context.getBean(StringRedisTemplate.class);
            var publisher = context.getBean(PhotoFeedPublisher.class);

            context.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                publisher.publishApprovedPhoto(photo);
                verify(redis, never()).convertAndSend(anyString(), any());
            });

            verify(redis).convertAndSend(eq("event-feed:" + photo.getEvent().getToken()), anyString());
        }
    }

    @Test
    void doesNotSendOnRollback() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            context.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                context.getBean(PhotoFeedPublisher.class).publishApprovedPhoto(photo);
                status.setRollbackOnly();
            });

            verify(context.getBean(StringRedisTemplate.class), never()).convertAndSend(anyString(), any());
        }
    }

    @Test
    void redisFailureAfterCommitDoesNotReachCaller() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            when(context.getBean(StringRedisTemplate.class).convertAndSend(anyString(), any()))
                    .thenThrow(new IllegalStateException("redis down"));

            assertThatCode(() -> context.getBean(TransactionTemplate.class).executeWithoutResult(
                    status -> context.getBean(PhotoFeedPublisher.class).publishApprovedPhoto(photo)))
                    .doesNotThrowAnyException();
        }
    }

    @Configuration
    @EnableTransactionManagement
    @Import(PhotoFeedPublisher.class)
    static class Config {

        @Bean
        PhotoFeedMapper photoFeedMapper() {
            return new PhotoFeedMapper(mock(PhotoReadUrlService.class));
        }

        @Bean
        StringRedisTemplate redisTemplate() {
            return mock(StringRedisTemplate.class);
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
            return new TransactionTemplate(transactionManager);
        }

        @Bean
        PlatformTransactionManager transactionManager() {
            return new AbstractPlatformTransactionManager() {
                @Override
                protected Object doGetTransaction() {
                    return new Object();
                }

                @Override
                protected void doBegin(Object transaction, TransactionDefinition definition) {
                }

                @Override
                protected void doCommit(DefaultTransactionStatus status) {
                }

                @Override
                protected void doRollback(DefaultTransactionStatus status) {
                }
            };
        }
    }
}
