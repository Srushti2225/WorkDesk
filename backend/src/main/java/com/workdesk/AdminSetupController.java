package com.workdesk;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Organization Setup", description = "Initial organization registration and first administrator setup")
class AdminSetupController {
    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final OrganizationRegistrationCodeGenerator codes;
    private final String configuredSetupKey;
    private final TransactionOperations transactions;

    AdminSetupController(
        UserRepository users,
        OrganizationRepository organizations,
        PasswordEncoder passwords,
        JwtService jwt,
        OrganizationRegistrationCodeGenerator codes,
        String configuredSetupKey
    ) {
        this(
            users,
            organizations,
            passwords,
            jwt,
            codes,
            configuredSetupKey,
            TransactionOperations.withoutTransaction()
        );
    }

    @Autowired
    AdminSetupController(
        UserRepository users,
        OrganizationRepository organizations,
        PasswordEncoder passwords,
        JwtService jwt,
        OrganizationRegistrationCodeGenerator codes,
        @Value("${ADMIN_SETUP_KEY:}") String configuredSetupKey,
        PlatformTransactionManager transactionManager
    ) {
        this(
            users,
            organizations,
            passwords,
            jwt,
            codes,
            configuredSetupKey,
            new TransactionTemplate(transactionManager)
        );
    }

    private AdminSetupController(
        UserRepository users,
        OrganizationRepository organizations,
        PasswordEncoder passwords,
        JwtService jwt,
        OrganizationRegistrationCodeGenerator codes,
        String configuredSetupKey,
        TransactionOperations transactions
    ) {
        this.users = users;
        this.organizations = organizations;
        this.passwords = passwords;
        this.jwt = jwt;
        this.codes = codes;
        this.configuredSetupKey = configuredSetupKey;
        this.transactions = transactions;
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
        summary = "Register organization and first admin",
        description = "Validates the setup key, creates an organization with a random employee registration code, and creates its first administrator."
    )
    synchronized InitialAdminResponse setupAdmin(@Valid @RequestBody InitialAdminSetupRequest request) {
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
        return transactions.execute(status -> {
            String organizationName = request.organizationName().trim();
            if (organizations.existsByNameIgnoreCase(organizationName)) {
                throw new ApiException(
                    HttpStatus.CONFLICT,
                    "An organization with those details is already registered."
                );
            }
            String email = request.email().trim().toLowerCase(Locale.ROOT);
            if (users.findByEmailIgnoreCase(email).isPresent()) {
                throw new ApiException(
                    HttpStatus.CONFLICT,
                    "The account or organization could not be created with those details."
                );
            }

            Organization organization = organizations.save(
                new Organization(organizationName, codes.generate(organizationName))
            );
            User admin = users.save(
                new User(
                    request.name().trim(),
                    email,
                    passwords.encode(request.password()),
                    Role.ADMIN,
                    organization
                )
            );
            UserDto user = new UserDto(
                admin.id,
                admin.name,
                admin.email,
                admin.role.name(),
                admin.active,
                admin.createdAt
            );
            OrganizationDto org = new OrganizationDto(
                organization.id,
                organization.name,
                organization.registrationCode,
                organization.registrationCodeActive,
                organization.active,
                organization.createdAt,
                0,
                0,
                0
            );
            return new InitialAdminResponse(jwt.issue(admin), user, org);
        });
    }

    private boolean hasConfiguredKey() {
        return configuredSetupKey.getBytes(StandardCharsets.UTF_8).length >= 32;
    }
}
