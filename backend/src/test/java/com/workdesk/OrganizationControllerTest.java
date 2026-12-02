package com.workdesk;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OrganizationControllerTest {
    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void adminCanViewAndManageOwnOrganizationsRegistrationCode() {
        UserRepository users = mock(UserRepository.class);
        OrganizationRepository orgs = mock(OrganizationRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization org = new Organization("Acme Technologies", "ACM-OLD1234567");
        org.id = 7L;
        User admin = new User("Admin A", "admin@acme.com", "hash", Role.ADMIN, org);
        admin.id = 1L;
        when(users.findByEmailIgnoreCase(admin.email)).thenReturn(Optional.of(admin));
        when(users.countByOrganization_IdAndRole(org.id, Role.EMPLOYEE)).thenReturn(4L);
        when(users.countByOrganization_IdAndRole(org.id, Role.AGENT)).thenReturn(2L);
        when(tickets.countByOrganization_Id(org.id)).thenReturn(9L);
        when(orgs.existsByRegistrationCode(anyString())).thenReturn(false);
        when(orgs.save(any(Organization.class))).thenAnswer(call -> call.getArgument(0));
        OrganizationController controller = new OrganizationController(
            users,
            orgs,
            tickets,
            new OrganizationRegistrationCodeGenerator(orgs)
        );
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                admin.email,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
            )
        );

        OrganizationDto details = controller.details();
        assertEquals("Acme Technologies", details.name());
        assertEquals("ACM-OLD1234567", details.registrationCode());
        assertEquals(4L, details.employees());
        assertEquals(2L, details.agents());
        assertEquals(9L, details.tickets());

        Map<String, Object> codeView = controller.registrationCode();
        assertEquals("ACM-OLD1234567", codeView.get("registrationCode"));
        assertEquals(true, codeView.get("active"));

        OrganizationDto deactivated = controller.setCodeActive(false);
        assertFalse(deactivated.registrationCodeActive());

        OrganizationDto regenerated = controller.regenerateCode();
        assertTrue(regenerated.registrationCodeActive());
        assertNotEquals("ACM-OLD1234567", regenerated.registrationCode());
        assertTrue(regenerated.registrationCode().matches("ACM-[A-HJ-NP-Z2-9]{10}"));
    }

    @Test
    void employeesAndAgentsCannotAccessOrganizationManagementEndpoints() {
        UserRepository users = mock(UserRepository.class);
        OrganizationRepository orgs = mock(OrganizationRepository.class);
        OrganizationController target = new OrganizationController(
            users,
            orgs,
            mock(TicketRepository.class),
            new OrganizationRegistrationCodeGenerator(orgs)
        );
        ProxyFactory factory = new ProxyFactory(target);
        factory.addAdvice(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        OrganizationController secured = (OrganizationController) factory.getProxy();

        for (String role : List.of("ROLE_EMPLOYEE", "ROLE_AGENT")) {
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                    "user@acme.com",
                    null,
                    List.of(new SimpleGrantedAuthority(role))
                )
            );
            assertThrows(AccessDeniedException.class, secured::details);
            assertThrows(AccessDeniedException.class, secured::registrationCode);
            assertThrows(AccessDeniedException.class, secured::regenerateCode);
            assertThrows(AccessDeniedException.class, () -> secured.setCodeActive(false));
        }
        verify(orgs, never()).save(any(Organization.class));
    }

    @Test
    void employeesAndAgentsCannotAccessPrivilegedUserOrTicketAdminEndpoints() {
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

        for (String role : List.of("ROLE_EMPLOYEE", "ROLE_AGENT")) {
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                    "user@acme.com",
                    null,
                    List.of(new SimpleGrantedAuthority(role))
                )
            );
            assertThrows(
                AccessDeniedException.class,
                () -> secured.createAgent(new RegisterRequest("New Agent", "agent@acme.com", "Strong-pass1!"))
            );
            assertThrows(
                AccessDeniedException.class,
                () -> secured.createAgentAccount(new RegisterRequest("New Agent", "agent2@acme.com", "Strong-pass1!"))
            );
            assertThrows(
                AccessDeniedException.class,
                () -> secured.createAdmin(new RegisterRequest("New Admin", "admin2@acme.com", "Strong-pass1!"))
            );
            assertThrows(AccessDeniedException.class, () -> secured.userList(null, null));
            assertThrows(AccessDeniedException.class, () -> secured.userDetail(1L));
            assertThrows(AccessDeniedException.class, () -> secured.active(1L, false));
            assertThrows(AccessDeniedException.class, () -> secured.assign(1L, 2L));
            assertThrows(AccessDeniedException.class, secured::charts);
        }
        verify(users, never()).save(any(User.class));
    }
}
