package com.workdesk;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Service
class OrganizationOnboardingService {
    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final OrganizationRegistrationCodeGenerator codes;
    private final TransactionOperations transactions;

    @Autowired
    OrganizationOnboardingService(
        UserRepository users,
        OrganizationRepository organizations,
        PasswordEncoder passwords,
        JwtService jwt,
        OrganizationRegistrationCodeGenerator codes,
        PlatformTransactionManager transactionManager
    ) {
        this(
            users,
            organizations,
            passwords,
            jwt,
            codes,
            new TransactionTemplate(transactionManager)
        );
    }

    OrganizationOnboardingService(
        UserRepository users,
        OrganizationRepository organizations,
        PasswordEncoder passwords,
        JwtService jwt,
        OrganizationRegistrationCodeGenerator codes,
        TransactionOperations transactions
    ) {
        this.users = users;
        this.organizations = organizations;
        this.passwords = passwords;
        this.jwt = jwt;
        this.codes = codes;
        this.transactions = transactions;
    }

    InitialAdminResponse registerPublicOrganization(PublicOrganizationRegistrationRequest request) {
        if (!request.password().equals(request.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Passwords do not match.");
        }
        return createOrganizationWithAdmin(
            request.organizationName(),
            request.adminName(),
            request.adminEmail(),
            request.password()
        );
    }

    synchronized InitialAdminResponse createOrganizationWithAdmin(
        String rawOrganizationName,
        String rawAdminName,
        String rawAdminEmail,
        String rawPassword
    ) {
        return transactions.execute(status -> {
            String organizationName = rawOrganizationName.trim();
            if (organizations.existsByNameIgnoreCase(organizationName)) {
                throw new ApiException(
                    HttpStatus.CONFLICT,
                    "An organization with those details is already registered."
                );
            }

            String email = rawAdminEmail.trim().toLowerCase(Locale.ROOT);
            if (users.findByEmailIgnoreCase(email).isPresent()) {
                throw new ApiException(
                    HttpStatus.CONFLICT,
                    "An account or organization with those details already exists."
                );
            }

            Organization organization = organizations.save(
                new Organization(organizationName, codes.generate(organizationName))
            );
            User admin = users.save(
                new User(
                    rawAdminName.trim(),
                    email,
                    passwords.encode(rawPassword),
                    Role.ADMIN,
                    organization
                )
            );
            UserDto userDto = new UserDto(
                admin.id,
                admin.name,
                admin.email,
                admin.role.name(),
                admin.active,
                admin.createdAt
            );
            OrganizationDto orgDto = new OrganizationDto(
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
            return new InitialAdminResponse(jwt.issue(admin), userDto, orgDto);
        });
    }
}

@Component
class RegistrationRateLimiter {
    private final int maxAttempts;
    private final Duration window;
    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();

    RegistrationRateLimiter() {
        this(5, 10, Clock.systemUTC());
    }

    @Autowired
    RegistrationRateLimiter(
        @Value("${app.org-registration-max-attempts:5}") int maxAttempts,
        @Value("${app.org-registration-window-minutes:10}") long windowMinutes
    ) {
        this(maxAttempts, windowMinutes, Clock.systemUTC());
    }

    RegistrationRateLimiter(int maxAttempts, long windowMinutes, Clock clock) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.window = Duration.ofMinutes(Math.max(1, windowMinutes));
        this.clock = clock;
    }

    void checkAllowed(HttpServletRequest request) {
        checkAllowed(resolveClientIp(request));
    }

    void checkAllowed(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "unknown" : clientKey.trim();
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);

        if (attempts.size() > 1000) {
            attempts.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    pruneExpired(entry.getValue(), cutoff);
                    return entry.getValue().isEmpty();
                }
            });
        }

        Deque<Instant> timestamps = attempts.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            pruneExpired(timestamps, cutoff);
            if (timestamps.size() >= maxAttempts) {
                throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many organization registration attempts. Please try again later."
                );
            }
            timestamps.addLast(now);
        }
    }

    private static void pruneExpired(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.removeFirst();
        }
    }

    private static String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma >= 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
