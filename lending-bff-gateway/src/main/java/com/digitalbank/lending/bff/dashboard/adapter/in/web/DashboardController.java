package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.dashboard.application.DashboardService;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.platform.security.CustomerRequestContextFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The customer endpoint for the Dashboard. It builds the request context and calls {@link
 * DashboardService}.
 */
@RestController
public final class DashboardController {

    private final CustomerRequestContextFactory contextFactory;
    private final DashboardService dashboardService;

    public DashboardController(
            CustomerRequestContextFactory contextFactory,
            DashboardService dashboardService
    ) {
        this.contextFactory = contextFactory;
        this.dashboardService = dashboardService;
    }

    @GetMapping("/api/v1/dashboard")
    public DashboardResponse getDashboard(
            JwtAuthenticationToken authentication,
            HttpServletRequest request
    ) {
        RequestContext context = contextFactory.create(authentication, request);
        return DashboardResponse.from(dashboardService.load(context));
    }
}
