package com.tourdulich.controller.admin;

import com.tourdulich.dto.admin.DashboardStats;
import com.tourdulich.service.DashboardService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - Thống kê", description = "Số liệu tổng quan cho trang quản trị (ROLE_ADMIN)")
@RestController
@RequestMapping("/api/admin/dashboard")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/stats")
    public DashboardStats stats(@RequestParam(defaultValue = "all") String period) {
        return dashboardService.stats(period);
    }
}
