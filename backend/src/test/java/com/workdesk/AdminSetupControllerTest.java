package com.workdesk;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminSetupControllerTest {
    private static final String SETUP_KEY = "private-random-setup-key-value-with-32-plus-chars";

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void firstAdminCreatesOrganizationAndIsAssociatedWithIt() {
        Fixture f = new Fixture(SETUP_KEY);
        InitialAdminResponse result = f.controller.setupAdmin(request(SETUP_KEY));
        assertEquals("ADMIN", result.user().role());
        assertEquals("Acme Support", result.organization().name());
        assertTrue(result.organization().registrationCode().matches("ACM-[A-HJ-NP-Z2-9]{10}"));
        assertEquals(f.saved.organization.id, result.organization().id());
        assertTrue(f.passwords.matches("Strong-pass1!", f.saved.password));
    }

    @Test
    void invalidInitialSetupKeyIsRejected() {
        Fixture f = new Fixture(SETUP_KEY);
        ApiException error = assertThrows(
            ApiException.class,
            () -> f.controller.setupAdmin(request("wrong-key"))
        );
        assertEquals(HttpStatus.FORBIDDEN, error.status);
        verify(f.users, never()).save(any(User.class));
    }

    @Test
    void duplicateOrganizationRegistrationIsRejected() {
        Fixture f = new Fixture(SETUP_KEY);
        f.existingName.set("Acme Support");
        ApiException error = assertThrows(
            ApiException.class,
            () -> f.controller.setupAdmin(request(SETUP_KEY))
        );
        assertEquals(HttpStatus.CONFLICT, error.status);
        verify(f.users, never()).save(any(User.class));
    }

    @Test
    void duplicateAdminEmailDuringSetupIsRejectedAndDoesNotCreateOrganization() {
        Fixture f = new Fixture(SETUP_KEY);
        Organization otherOrg = new Organization("Other Org", "OTH-ABCDEFGHJK");
        otherOrg.id = 5L;
        when(f.users.findByEmailIgnoreCase("first@example.com"))
            .thenReturn(Optional.of(new User("Existing", "first@example.com", "hash", Role.EMPLOYEE, otherOrg)));
        ApiException error = assertThrows(
            ApiException.class,
            () -> f.controller.setupAdmin(request(SETUP_KEY))
        );
        assertEquals(HttpStatus.CONFLICT, error.status);
        assertFalse(error.getMessage().contains("Other Org"));
        verify(f.organizations, never()).save(any(Organization.class));
        verify(f.users, never()).save(any(User.class));
    }

    @Test
    void concurrentRequestsCannotCreateDuplicateOrganizationsOrAdmins() throws Exception {
        Fixture f = new Fixture(SETUP_KEY);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Object> submit = () -> {
                start.await();
                try {
                    return f.controller.setupAdmin(request(SETUP_KEY));
                } catch (ApiException e) {
                    return e;
                }
            };
            Future<Object> first = pool.submit(submit);
            Future<Object> second = pool.submit(submit);
            start.countDown();
            Object a = first.get(5, TimeUnit.SECONDS);
            Object b = second.get(5, TimeUnit.SECONDS);
            assertEquals(1, java.util.stream.Stream.of(a, b).filter(InitialAdminResponse.class::isInstance).count());
            assertEquals(1, java.util.stream.Stream.of(a, b).filter(ApiException.class::isInstance).count());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void unauthenticatedUserCannotCreateAnAdditionalAdmin() {
        UserRepository users = mock(UserRepository.class);
        WorkDeskController target = new WorkDeskController(
            users,
            mock(OrganizationRepository.class),
            mock(TicketRepository.class),
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder(),
            mock(JwtService.class)
        );
        ProxyFactory factory = new ProxyFactory(target);
        factory.addAdvice(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        WorkDeskController secured = (WorkDeskController) factory.getProxy();
        assertThrows(
            AuthenticationException.class,
            () -> secured.createAdmin(new RegisterRequest("New Admin", "new-admin@example.com", "Strong-pass1!"))
        );
        verify(users, never()).save(any(User.class));
    }

    private static InitialAdminSetupRequest request(String key) {
        return new InitialAdminSetupRequest(
            "First Admin",
            "first@example.com",
            "Acme Support",
            "Strong-pass1!",
            key
        );
    }

    private static final class Fixture {
        final UserRepository users = mock(UserRepository.class);
        final OrganizationRepository organizations = mock(OrganizationRepository.class);
        final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
        final AtomicReference<String> existingName = new AtomicReference<>();
        final AdminSetupController controller;
        User saved;

        Fixture(String key) {
            when(organizations.existsByNameIgnoreCase(anyString())).thenAnswer(call -> {
                String name = existingName.get();
                return name != null && name.equalsIgnoreCase(call.getArgument(0));
            });
            when(organizations.existsByRegistrationCode(anyString())).thenReturn(false);
            when(organizations.save(any(Organization.class))).thenAnswer(call -> {
                Organization org = call.getArgument(0);
                org.id = 81L;
                existingName.set(org.name);
                return org;
            });
            when(users.save(any(User.class))).thenAnswer(call -> {
                saved = call.getArgument(0);
                saved.id = 92L;
                return saved;
            });
            JwtService jwt = mock(JwtService.class);
            when(jwt.issue(any(User.class))).thenReturn("signed-token");
            controller = new AdminSetupController(
                users,
                organizations,
                passwords,
                jwt,
                new OrganizationRegistrationCodeGenerator(organizations),
                key
            );
        }
    }
}
