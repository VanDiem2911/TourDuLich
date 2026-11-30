package com.tourdulich.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * Chuyển biến môi trường {@code REDIS_URL} thành {@code spring.data.redis.url} CHỈ KHI nó có giá trị.
 *
 * <p>Không thể viết {@code url: ${REDIS_URL:}} trong application.yml: khi không dùng Redis, Spring Boot nhận url rỗng và
 * báo "Invalid Redis URL ''" làm app không khởi động (dòng "REDIS_URL=" để trống trong .env cũng ra rỗng chứ không phải
 * "chưa đặt"). Làm ở đây thì để trống hoặc không đặt đều có nghĩa là tắt cache Redis. Đặt ở cuối danh sách nguồn cấu hình
 * nên nếu ai đặt thẳng {@code spring.data.redis.url} (hoặc SPRING_DATA_REDIS_URL) thì giá trị đó được ưu tiên.
 * Chạy sau khi file .env đã được nạp.
 */
public class RedisUrlEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String SOURCE_NAME = "redisUrlFromEnv";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String url = environment.getProperty("REDIS_URL");
        if (StringUtils.hasText(url)) {
            environment.getPropertySources().addLast(
                    new MapPropertySource(SOURCE_NAME, Map.of("spring.data.redis.url", url.trim())));
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
