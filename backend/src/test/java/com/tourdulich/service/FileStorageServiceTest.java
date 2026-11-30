package com.tourdulich.service;

import com.tourdulich.config.AppProperties;
import com.tourdulich.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileStorageServiceTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @TempDir
    Path dir;

    private FileStorageService service(CloudinaryClient cloudinary) {
        AppProperties props = new AppProperties(null, null, null, null, null, new AppProperties.Upload(dir.toString(), null), null);
        return new FileStorageService(props, cloudinary);
    }

    private static CloudinaryClient cloudinary(boolean configured) {
        CloudinaryClient c = mock(CloudinaryClient.class);
        when(c.isConfigured()).thenReturn(configured);
        return c;
    }

    @Test
    void withoutCloudinaryTheImageIsSavedOnDiskAndServedFromUploads() throws IOException {
        CloudinaryClient off = cloudinary(false);

        String url = service(off).storeImage(new MockMultipartFile("file", "a.png", "image/png", PNG));

        assertTrue(url.startsWith("/uploads/") && url.endsWith(".png"), url);
        assertEquals(1, Files.list(dir).count());
        verify(off, never()).upload(any(), any());
    }

    @Test
    void withCloudinaryTheImageIsSentThereAndNothingIsWrittenToDisk() throws IOException {
        CloudinaryClient on = cloudinary(true);
        when(on.upload(any(), endsWith(".jpg"))).thenReturn("https://res.cloudinary.com/demo/image/upload/f_auto,q_auto/x.jpg");

        String url = service(on).storeImage(new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG));

        assertEquals("https://res.cloudinary.com/demo/image/upload/f_auto,q_auto/x.jpg", url);
        assertEquals(0, Files.list(dir).count());
    }

    @Test
    void typeIsDetectedFromContentNotFromTheClientSuppliedNameOrContentType() {
        CloudinaryClient off = cloudinary(false);
        MockMultipartFile fake = new MockMultipartFile("file", "virus.jpg", "image/jpeg", "<script>alert(1)</script>".getBytes());

        ApiException e = assertThrows(ApiException.class, () -> service(off).storeImage(fake));

        assertEquals(400, e.getStatus().value());
    }

    @Test
    void emptyAndOversizedFilesAreRejected() {
        FileStorageService s = service(cloudinary(false));
        assertThrows(ApiException.class, () -> s.storeImage(null));
        assertThrows(ApiException.class, () -> s.storeImage(new MockMultipartFile("file", "a.png", "image/png", new byte[0])));
        byte[] big = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertThrows(ApiException.class, () -> s.storeImage(new MockMultipartFile("file", "a.png", "image/png", big)));
    }
}
