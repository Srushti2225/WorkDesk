package com.workdesk;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Organization Setup", description = "Public and operator-assisted organization registration")
class AdminSetupController {
    private final OrganizationOnboardingService onboarding;
    private final RegistrationRateLimiter rateLimiter;
    private final String configuredSetupKey;

    AdminSetupController(
        UserRepository users,
        OrganizationRepository organizations,
        PasswordEncoder passwords,
        JwtService jwt,
        OrganizationRegistrationCodeGenerator codes,
        String configuredSetupKey
    ) {
        this(
            new OrganizationOnboardingService(
                users,
                organizations,
                passwords,
                jwt,
                codes,
                TransactionOperations.withoutTransaction()
            ),
            new RegistrationRateLimiter(),
            configuredSetupKey
        );
    }

    @Autowired
    AdminSetupController(
        OrganizationOnboardingService onboarding,
        RegistrationRateLimiter rateLimiter,
        @Value("${ADMIN_SETUP_KEY:}") String configuredSetupKey
    ) {
        this.onboarding = onboarding;
        this.rateLimiter = rateLimiter;
        this.configuredSetupKey = configuredSetupKey;
    }

    @GetMapping("/setup-status")
    @Operation(
        summary = "Check setup key availability",
        description = "Reports whether ADMIN_SETUP_KEY is configured on the backend without exposing the key."
    )
    Map<String, Boolean> status() {
        return Map.of("available", hasConfiguredKey());
    }

    @PostMapping("/setup-admin")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
        summary = "Register organization and first admin using setup key",
        description = "Validates the backend setup key, creates an organization with a random employee registration code, and creates its first administrator."
    )
    InitialAdminResponse setupAdmin(@Valid @RequestBody InitialAdminSetupRequest request) {
        if (!hasConfiguredKey()) {
            throw new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Initial administrator setup requires an ADMIN_SETUP_KEY of at least 32 characters."
            );
        }
        if (!MessageDigest.isEqual(
            configuredSetupKey.getBytes(StandardCharsets.UTF_8),
            request.setupKey().getBytes(StandardCharsets.UTF_8)
        )) {
            throw new ApiException(HttpStatus.FORBIDDEN, "The initial setup key is invalid.");
        }
        return onboarding.createOrganizationWithAdmin(
            request.organizationName(),
            request.name(),
            request.email(),
            request.password()
        );
    }

    @PostMapping("/register-organization")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
        summary = "Public organization registration",
        description = "Allows anyone to register a new organization and become its first Admin without an ADMIN_SETUP_KEY. Rate-limited per client IP."
    )
    InitialAdminResponse registerOrganization(
        @Valid @RequestBody PublicOrganizationRegistrationRequest request,
        HttpServletRequest httpRequest
    ) {
        rateLimiter.checkAllowed(httpRequest);
        return onboarding.registerPublicOrganization(request);
    }

    private boolean hasConfiguredKey() {
        return configuredSetupKey.getBytes(StandardCharsets.UTF_8).length >= 32;
    }
}
