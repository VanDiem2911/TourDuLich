package com.tourdulich.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RedisUrlEnvironmentPostProcessorTest {

    private static MockEnvironment run(MockEnvironment env) {
        new RedisUrlEnvironmentPostProcessor().postProcessEnvironment(env, null);
        return env;
    }

    @Test
    void unsetMeansCachingOff() {
        assertNull(run(new MockEnvironment()).getProperty("spring.data.redis.url"));
    }

    /** Dòng "REDIS_URL=" để trống trong .env: biến tồn tại nhưng rỗng, phải coi như chưa đặt (nếu không Boot báo "Invalid Redis URL ''"). */
    @Test
    void blankMeansCachingOff() {
        assertNull(run(new MockEnvironment().withProperty("REDIS_URL", "")).getProperty("spring.data.redis.url"));
        assertNull(run(new MockEnvironment().withProperty("REDIS_URL", "   ")).getProperty("spring.data.redis.url"));
    }

    @Test
    void valueIsPassedToSpringDataRedis() {
        MockEnvironment env = run(new MockEnvironment().withProperty("REDIS_URL", " rediss://:pw@cache.example.com:6379 "));
        assertEquals("rediss://:pw@cache.example.com:6379", env.getProperty("spring.data.redis.url"));
    }

    @Test
    void explicitSpringDataRedisUrlWins() {
        MockEnvironment env = new MockEnvironment().withProperty("REDIS_URL", "redis://from-env:6379");
        env.getPropertySources().addFirst(new MapPropertySource("explicit", Map.of("spring.data.redis.url", "redis://explicit:6379")));
        assertEquals("redis://explicit:6379", run(env).getProperty("spring.data.redis.url"));
    }
}
