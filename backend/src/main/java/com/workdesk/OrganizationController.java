package com.workdesk;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/organization")
@Tag(
    name = "Organization Management",
    description = "Admin-only management of the current organization and its employee registration code"
)
class OrganizationController {
    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final TicketRepository tickets;
    private final OrganizationRegistrationCodeGenerator codes;

    OrganizationController(
        UserRepository users,
        OrganizationRepository organizations,
        TicketRepository tickets,
        OrganizationRegistrationCodeGenerator codes
    ) {
        this.users = users;
        this.organizations = organizations;
        this.tickets = tickets;
        this.codes = codes;
    }

    private User currentAdmin() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = users.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in."));
        if (!user.active || user.organization == null || !user.organization.active) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in.");
        }
        if (user.role != Role.ADMIN) {
            throw new ApiException(
                HttpStatus.FORBIDDEN,
                "Only organization administrators can manage organization settings."
            );
        }
        return user;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(
        summary = "Get current organization details",
        description = "Returns the authenticated administrator's organization metadata, registration code, and member/ticket counts."
    )
    OrganizationDto details() {
        return dto(currentAdmin().organization);
    }

    @GetMapping("/registration-code")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(
        summary = "View organization registration code",
        description = "Returns the current organization's employee registration code and activation status."
    )
    Map<String, Object> registrationCode() {
        Organization organization = currentAdmin().organization;
        return Map.of(
            "registrationCode", organization.registrationCode,
            "active", organization.registrationCodeActive
        );
    }

    @PostMapping("/registration-code/regenerate")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @Operation(
        summary = "Regenerate organization registration code",
        description = "Generates a new cryptographically random registration code and activates it for the current organization."
    )
    OrganizationDto regenerateCode() {
        Organization organization = currentAdmin().organization;
        organization.registrationCode = codes.generate(organization.name);
        organization.registrationCodeActive = true;
        organization.updatedAt = Instant.now();
        return dto(organizations.save(organization));
    }

    @PatchMapping("/registration-code")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @Operation(
        summary = "Activate or deactivate registration code",
        description = "Enables or disables employee sign-up with the current organization's registration code."
    )
    OrganizationDto setCodeActive(@RequestParam boolean active) {
        Organization organization = currentAdmin().organization;
        organization.registrationCodeActive = active;
        organization.updatedAt = Instant.now();
        return dto(organizations.save(organization));
    }

    private OrganizationDto dto(Organization organization) {
        Long id = organization.id;
        return new OrganizationDto(
            id,
            organization.name,
            organization.registrationCode,
            organization.registrationCodeActive,
            organization.active,
            organization.createdAt,
            users.countByOrganization_IdAndRole(id, Role.EMPLOYEE),
            users.countByOrganization_IdAndRole(id, Role.AGENT),
            tickets.countByOrganization_Id(id)
        );
    }
}

@org.springframework.stereotype.Component
class OrganizationRegistrationCodeGenerator {
    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();
    private final OrganizationRepository organizations;

    OrganizationRegistrationCodeGenerator(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    String generate(String organizationName) {
        String prefix = organizationName.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        prefix = (prefix + "ORG").substring(0, 3);
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder code = new StringBuilder(prefix).append('-');
            for (int i = 0; i < 10; i++) {
                code.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
            }
            if (!organizations.existsByRegistrationCode(code.toString())) {
                return code.toString();
            }
        }
        throw new IllegalStateException("Could not generate a unique organization registration code.");
    }
}
