package com.tourdulich.service;

import com.tourdulich.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dựng bean bằng Spring thật (không new tay): CloudinaryClient có hai constructor nên nếu thiếu @Autowired thì app
 * không khởi động được, điều mà các unit test gọi constructor trực tiếp không phát hiện ra.
 */
class CloudinaryClientWiringTest {

    @Configuration
    @EnableConfigurationProperties(AppProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class, CloudinaryClient.class)
            .withPropertyValues("app.upload.dir=./uploads-test");

    @Test
    void startsAndIsDisabledWhenCloudinaryIsNotConfigured() {
        runner.withPropertyValues("app.upload.cloudinary.cloud-name=", "app.upload.cloudinary.api-key=",
                "app.upload.cloudinary.api-secret=").run(ctx -> {
            assertNull(ctx.getStartupFailure());
            assertFalse(ctx.getBean(CloudinaryClient.class).isConfigured());
        });
    }

    @Test
    void startsAndIsEnabledWhenAllThreeValuesAreSet() {
        runner.withPropertyValues("app.upload.cloudinary.cloud-name=demo", "app.upload.cloudinary.api-key=k",
                "app.upload.cloudinary.api-secret=s", "app.upload.cloudinary.folder=tourdulich").run(ctx -> {
            assertNull(ctx.getStartupFailure());
            assertTrue(ctx.getBean(CloudinaryClient.class).isConfigured());
        });
    }

    @Test
    void oneMissingValueKeepsItDisabled() {
        runner.withPropertyValues("app.upload.cloudinary.cloud-name=demo", "app.upload.cloudinary.api-key=k",
                "app.upload.cloudinary.api-secret=").run(ctx -> assertFalse(ctx.getBean(CloudinaryClient.class).isConfigured()));
    }

    @Test
    void startsWhenThereIsNoCloudinarySectionAtAll() {
        runner.run(ctx -> {
            assertNull(ctx.getStartupFailure());
            assertFalse(ctx.getBean(CloudinaryClient.class).isConfigured());
        });
    }
}
