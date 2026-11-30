package com.tourdulich.cache;

import io.lettuce.core.ClientOptions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dựng context Spring Boot thật (auto-config Redis + cấu hình cache) để chắc chắn app khởi động được cả khi có lẫn khi
 * không có Redis. Lettuce kết nối lười nên không cần Redis thật.
 */
class RedisCacheStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, RedisAutoConfiguration.class))
            .withUserConfiguration(CachingConfig.class, RedisCacheConfig.class)
            .withPropertyValues("spring.data.redis.timeout=500ms", "spring.data.redis.connect-timeout=1s");

    @Test
    void startsWithoutRedisAndCachingIsOff() {
        runner.run(ctx -> {
            assertTrue(ctx.getStartupFailure() == null, String.valueOf(ctx.getStartupFailure()));
            assertInstanceOf(NoOpCacheManager.class, ctx.getBean(CacheManager.class));
        });
    }

    @Test
    void startsWithRedisUrlAndCachingIsOn() {
        runner.withPropertyValues("spring.data.redis.url=redis://localhost:6390").run(ctx -> {
            assertTrue(ctx.getStartupFailure() == null, String.valueOf(ctx.getStartupFailure()));
            RedisCacheManager manager = assertInstanceOf(RedisCacheManager.class, ctx.getBean(CacheManager.class));
            assertNotNull(manager);
        });
    }

    /** Redis chết thì lệnh bị từ chối ngay (không xếp hàng chờ), và vẫn giữ timeout lệnh/kết nối đã cấu hình. */
    @Test
    void lettuceFailsFastAndKeepsConfiguredTimeouts() {
        runner.withPropertyValues("spring.data.redis.url=redis://localhost:6390").run(ctx -> {
            LettuceConnectionFactory factory = ctx.getBean(LettuceConnectionFactory.class);
            ClientOptions options = factory.getClientConfiguration().getClientOptions().orElseThrow();
            assertEquals(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS, options.getDisconnectedBehavior());
            assertEquals(Duration.ofSeconds(1), options.getSocketOptions().getConnectTimeout());
            assertTrue(options.getTimeoutOptions().isTimeoutCommands());
            assertEquals(Duration.ofMillis(500), factory.getClientConfiguration().getCommandTimeout());
        });
    }
}
