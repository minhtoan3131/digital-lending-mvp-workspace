package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.dashboard.application.DashboardService;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.platform.security.CustomerRequestContextFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provides the customer HTTP endpoint for the Dashboard.
 *
 * <p>The controller receives an authentication that Spring Security has
 * already verified. It creates a safe request context and delegates the
 * Dashboard behavior to {@link DashboardService}.
 *
 * <p>The controller does not call CRM or Core Balance clients directly.
 */
@RestController
public final class DashboardController {

    private final CustomerRequestContextFactory contextFactory;
    private final DashboardService dashboardService;

    /**
     * Creates the Dashboard controller.
     *
     * @param contextFactory the factory for verified customer request contexts
     * @param dashboardService the Dashboard application service
     */
    public DashboardController(
            CustomerRequestContextFactory contextFactory,
            DashboardService dashboardService
    ) {
        this.contextFactory = contextFactory;
        this.dashboardService = dashboardService;
    }

    /**
     * Returns the Dashboard for the authenticated customer.
     *
     * @param authentication the verified Customer JWT authentication
     * @param request the current HTTP request with correlation metadata
     * @return the public Dashboard response
     */
    @GetMapping("/api/v1/dashboard")
    public DashboardResponse getDashboard(
            JwtAuthenticationToken authentication,
            HttpServletRequest request
    ) {
        RequestContext context = contextFactory.create(authentication, request);
        return DashboardResponse.from(dashboardService.load(context));
    }
}
