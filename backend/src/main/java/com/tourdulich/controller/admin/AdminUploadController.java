package com.tourdulich.controller.admin;

import com.tourdulich.dto.admin.UploadResponse;
import com.tourdulich.service.FileStorageService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Admin - Tải ảnh", description = "Tải ảnh tour lên: lưu trên Cloudinary nếu đã cấu hình CLOUDINARY_CLOUD_NAME và CLOUDINARY_UPLOAD_PRESET, không thì lưu trên máy chủ (ROLE_ADMIN)")
@RestController
@RequestMapping("/api/admin/uploads")
@RequiredArgsConstructor
public class AdminUploadController {

    private final FileStorageService storageService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadResponse upload(@RequestParam("file") MultipartFile file) {
        return new UploadResponse(storageService.storeImage(file));
    }
}
