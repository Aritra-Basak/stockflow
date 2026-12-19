package com.aritra.stockflow.api;

import com.aritra.stockflow.dto.DashboardResponse;
import com.aritra.stockflow.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/dashboard")
@Tag(name = "4. Dashboard", description = "Summary figures for the home screen")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @Operation(summary = "Get dashboard summary", description = "Admins see figures for all orders, customers for their own.")
    public DashboardResponse getSummary(Principal principal) {
        return dashboardService.getSummary(principal.getName());
    }
}
