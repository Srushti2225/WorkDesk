package com.workdesk;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class PublicOrganizationRegistrationTest {
    private static final String JWT_SECRET = "0123456789abcdef0123456789abcdef";
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void publicRegistrationCreatesOrganizationFirstAdminRegistrationCodeAndValidJwtWithoutSetupKey() throws Exception {
        Fixture f = new Fixture();
        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.setRemoteAddr("203.0.113.10");

        InitialAdminResponse response = f.controller.registerOrganization(
            new PublicOrganizationRegistrationRequest(
                "  Nova Cloud Systems  ",
                "  Avery Patel  ",
                "  Avery.Patel@NovaCloud.com  ",
                "Strong-pass1!",
                "Strong-pass1!"
            ),
            httpRequest
        );

        assertNotNull(response.token());
        assertEquals("ADMIN", response.user().role());
        assertEquals("avery.patel@novacloud.com", response.user().email());
        assertEquals("Avery Patel", response.user().name());
        assertEquals("Nova Cloud Systems", response.organization().name());
        assertTrue(response.organization().registrationCodeActive());
        assertTrue(response.organization().registrationCode().matches("NOV-[A-HJ-NP-Z2-9]{10}"));

        assertNotNull(f.savedUser);
        assertEquals(Role.ADMIN, f.savedUser.role);
        assertSame(f.savedOrg, f.savedUser.organization);
        assertNotEquals("Strong-pass1!", f.savedUser.password);
        assertTrue(f.passwords.matches("Strong-pass1!", f.savedUser.password));

        // Verify the issued JWT authenticates the newly created Admin in JwtFilter
        when(f.users.findByEmailIgnoreCase("avery.patel@novacloud.com")).thenReturn(Optional.of(f.savedUser));
        JwtFilter filter = new JwtFilter(f.jwt, f.users);
        MockHttpServletRequest authReq = new MockHttpServletRequest();
        authReq.addHeader("Authorization", "Bearer " + response.token());
        filter.doFilter(authReq, new MockHttpServletResponse(), mock(FilterChain.class));
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        assertEquals("avery.patel@novacloud.com", auth.getName());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));
    }

    @Test
    void duplicateEmailIsRejectedAndDoesNotCreateOrganization() {
        Fixture f = new Fixture();
        Organization existingOrg = new Organization("Existing Co", "EXI-ABCDEFGHJK");
        existingOrg.id = 12L;
        when(f.users.findByEmailIgnoreCase("avery@novacloud.com"))
            .thenReturn(Optional.of(new User("Existing", "avery@novacloud.com", "hash", Role.EMPLOYEE, existingOrg)));

        ApiException error = assertThrows(
            ApiException.class,
            () -> f.controller.registerOrganization(
                new PublicOrganizationRegistrationRequest(
                    "Nova Cloud",
                    "Avery",
                    "AVERY@novacloud.com",
                    "Strong-pass1!",
                    "Strong-pass1!"
                ),
                new MockHttpServletRequest()
            )
        );
        assertEquals(HttpStatus.CONFLICT, error.status);
        assertFalse(error.getMessage().contains("Existing Co"));
        verify(f.organizations, never()).save(any(Organization.class));
        verify(f.users, never()).save(any(User.class));
    }

    @Test
    void duplicateOrganizationNameIsRejected() {
        Fixture f = new Fixture();
        when(f.organizations.existsByNameIgnoreCase("Nova Cloud")).thenReturn(true);

        ApiException error = assertThrows(
            ApiException.class,
            () -> f.controller.registerOrganization(
                new PublicOrganizationRegistrationRequest(
                    "  Nova Cloud  ",
                    "Avery",
                    "avery@novacloud.com",
                    "Strong-pass1!",
                    "Strong-pass1!"
                ),
                new MockHttpServletRequest()
            )
        );
        assertEquals(HttpStatus.CONFLICT, error.status);
        verify(f.organizations, never()).save(any(Organization.class));
        verify(f.users, never()).save(any(User.class));
    }

    @Test
    void invalidInputsAndPasswordMismatchAreRejected() {
        Fixture f = new Fixture();
        ApiException mismatch = assertThrows(
            ApiException.class,
            () -> f.controller.registerOrganization(
                new PublicOrganizationRegistrationRequest(
                    "Nova Cloud",
                    "Avery",
                    "avery@novacloud.com",
                    "Strong-pass1!",
                    "Different-pass1!"
                ),
                new MockHttpServletRequest()
            )
        );
        assertEquals(HttpStatus.BAD_REQUEST, mismatch.status);

        Set<ConstraintViolation<PublicOrganizationRegistrationRequest>> violations = validator.validate(
            new PublicOrganizationRegistrationRequest("", "A", "not-an-email", "weak", "")
        );
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("organizationName")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("adminName")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("adminEmail")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("password")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("confirmPassword")));
    }

    @Test
    void publicOrganizationDtoIgnoresClientSuppliedRoleAndOrganizationId() throws Exception {
        List<String> fields = Arrays.stream(PublicOrganizationRegistrationRequest.class.getRecordComponents())
            .map(RecordComponent::getName)
            .toList();
        assertEquals(List.of("organizationName", "adminName", "adminEmail", "password", "confirmPassword"), fields);

        ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        String payload = """
            {
              "organizationName": "Shield Corp",
              "adminName": "Sam Lee",
              "adminEmail": "sam@shield.io",
              "password": "Strong-pass1!",
              "confirmPassword": "Strong-pass1!",
              "role": "EMPLOYEE",
              "organizationId": 999
            }
            """;
        PublicOrganizationRegistrationRequest req = mapper.readValue(
            payload,
            PublicOrganizationRegistrationRequest.class
        );

        Fixture f = new Fixture();
        InitialAdminResponse res = f.controller.registerOrganization(req, new MockHttpServletRequest());
        assertEquals("ADMIN", res.user().role());
        assertEquals(51L, res.organization().id());
        assertEquals(51L, f.savedUser.organization.id);
    }

    @Test
    void transactionRollsBackIfAdminCreationFails() {
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        UserRepository users = mock(UserRepository.class);
        OrganizationRepository organizations = mock(OrganizationRepository.class);
        BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
        JwtService jwt = new JwtService(JWT_SECRET);

        when(organizations.existsByNameIgnoreCase(anyString())).thenReturn(false);
        when(organizations.existsByRegistrationCode(anyString())).thenReturn(false);
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(organizations.save(any(Organization.class))).thenAnswer(call -> {
            Organization org = call.getArgument(0);
            org.id = 77L;
            return org;
        });
        when(users.save(any(User.class))).thenThrow(new DataIntegrityViolationException("Simulated DB failure"));

        OrganizationOnboardingService onboarding = new OrganizationOnboardingService(
            users,
            organizations,
            passwords,
            jwt,
            new OrganizationRegistrationCodeGenerator(organizations),
            txManager
        );
        AdminSetupController controller = new AdminSetupController(onboarding, new RegistrationRateLimiter(), "");

        assertThrows(
            DataIntegrityViolationException.class,
            () -> controller.registerOrganization(
                new PublicOrganizationRegistrationRequest(
                    "Rollback Org",
                    "Pat Admin",
                    "pat@rollback.io",
                    "Strong-pass1!",
                    "Strong-pass1!"
                ),
                new MockHttpServletRequest()
            )
        );

        assertEquals(1, txManager.begun.get());
        assertEquals(1, txManager.rolledBack.get());
        assertEquals(0, txManager.committed.get());
    }

    @Test
    void rateLimiterBlocksExcessiveAttemptsAndResetsAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-02T10:00:00Z"));
        RegistrationRateLimiter limiter = new RegistrationRateLimiter(2, 10, clock);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Forwarded-For", "198.51.100.42, 10.0.0.1");

        limiter.checkAllowed(req);
        limiter.checkAllowed(req);
        ApiException blocked = assertThrows(ApiException.class, () -> limiter.checkAllowed(req));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, blocked.status);

        // Different IP is unaffected
        MockHttpServletRequest otherIp = new MockHttpServletRequest();
        otherIp.setRemoteAddr("198.51.100.99");
        assertDoesNotThrow(() -> limiter.checkAllowed(otherIp));

        // After 10-minute window passes, the first IP is allowed again
        clock.advanceSeconds(601);
        assertDoesNotThrow(() -> limiter.checkAllowed(req));
    }

    private static final class Fixture {
        final UserRepository users = mock(UserRepository.class);
        final OrganizationRepository organizations = mock(OrganizationRepository.class);
        final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
        final JwtService jwt = new JwtService(JWT_SECRET);
        final AdminSetupController controller;
        Organization savedOrg;
        User savedUser;

        Fixture() {
            when(organizations.existsByNameIgnoreCase(anyString())).thenReturn(false);
            when(organizations.existsByRegistrationCode(anyString())).thenReturn(false);
            when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
            when(organizations.save(any(Organization.class))).thenAnswer(call -> {
                savedOrg = call.getArgument(0);
                savedOrg.id = 51L;
                return savedOrg;
            });
            when(users.save(any(User.class))).thenAnswer(call -> {
                savedUser = call.getArgument(0);
                savedUser.id = 88L;
                return savedUser;
            });

            OrganizationOnboardingService onboarding = new OrganizationOnboardingService(
                users,
                organizations,
                passwords,
                jwt,
                new OrganizationRegistrationCodeGenerator(organizations),
                org.springframework.transaction.support.TransactionOperations.withoutTransaction()
            );
            // Empty setupKey confirms public registration does not depend on ADMIN_SETUP_KEY
            controller = new AdminSetupController(onboarding, new RegistrationRateLimiter(), "");
        }
    }

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        final AtomicInteger begun = new AtomicInteger();
        final AtomicInteger committed = new AtomicInteger();
        final AtomicInteger rolledBack = new AtomicInteger();

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begun.incrementAndGet();
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            committed.incrementAndGet();
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rolledBack.incrementAndGet();
        }
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advanceSeconds(long seconds) {
            current = current.plusSeconds(seconds);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
