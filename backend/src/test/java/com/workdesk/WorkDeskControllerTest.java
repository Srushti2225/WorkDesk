package com.workdesk;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkDeskControllerTest {
    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void publicRegistrationAlwaysCreatesEmployeeInCodeOrganizationAndHashesPassword() {
        UserRepository users = mock(UserRepository.class);
        OrganizationRepository orgs = mock(OrganizationRepository.class);
        Organization org = org(1L, "Acme");
        when(orgs.findByRegistrationCodeAndActiveTrueAndRegistrationCodeActiveTrue("ACM-ABCDEFGHJK"))
            .thenReturn(Optional.of(org));
        when(users.save(any(User.class))).thenAnswer(call -> {
            User user = call.getArgument(0);
            user.id = 10L;
            return user;
        });
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        WorkDeskController controller = controller(
            users,
            orgs,
            mock(TicketRepository.class),
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            encoder
        );

        UserDto created = controller.register(new EmployeeRegistrationRequest(
            "Pat User",
            "PAT@example.com",
            "Strong-pass1!",
            "Strong-pass1!",
            "ACM-ABCDEFGHJK"
        ));
        assertEquals("EMPLOYEE", created.role());
        var saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertSame(org, saved.getValue().organization);
        assertTrue(encoder.matches("Strong-pass1!", saved.getValue().password));
    }

    @Test
    void invalidOrRevokedOrganizationCodeIsRejected() {
        OrganizationRepository orgs = mock(OrganizationRepository.class);
        WorkDeskController controller = controller(
            mock(UserRepository.class),
            orgs,
            mock(TicketRepository.class),
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder()
        );
        assertEquals(
            HttpStatus.BAD_REQUEST,
            assertThrows(
                ApiException.class,
                () -> controller.register(new EmployeeRegistrationRequest(
                    "Pat",
                    "p@example.com",
                    "Strong-pass1!",
                    "Strong-pass1!",
                    "BAD-CODE"
                ))
            ).status
        );
    }

    @Test
    void employeeCannotReadAnotherEmployeesTicketWithinTheSameOrganization() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization org = org(1L, "Acme");
        User employee = user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, org);
        User other = user(2L, "Sam", "sam@example.com", Role.EMPLOYEE, org);
        Ticket ticket = ticket(7L, org, other, null);
        when(users.findByEmailIgnoreCase(employee.email)).thenReturn(Optional.of(employee));
        when(tickets.findDetailedByIdAndOrganizationId(7L, org.id)).thenReturn(Optional.of(ticket));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(employee.email, null)
        );
        try {
            assertEquals(
                HttpStatus.FORBIDDEN,
                assertThrows(
                    ApiException.class,
                    () -> controller(
                        users,
                        mock(OrganizationRepository.class),
                        tickets,
                        mock(CommentRepository.class),
                        mock(HistoryRepository.class),
                        new BCryptPasswordEncoder()
                    ).detail(7L)
                ).status
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void ticketsFromOtherOrganizationsReturnNotFound() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization orgA = org(1L, "A");
        Organization orgB = org(2L, "B");
        User employee = user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, orgA);
        when(users.findByEmailIgnoreCase(employee.email)).thenReturn(Optional.of(employee));
        when(tickets.findDetailedByIdAndOrganizationId(99L, orgA.id)).thenReturn(Optional.empty());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(employee.email, null)
        );
        try {
            assertEquals(
                HttpStatus.NOT_FOUND,
                assertThrows(
                    ApiException.class,
                    () -> controller(
                        users,
                        mock(OrganizationRepository.class),
                        tickets,
                        mock(CommentRepository.class),
                        mock(HistoryRepository.class),
                        new BCryptPasswordEncoder()
                    ).detail(99L)
                ).status
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void createdTicketsInheritTheAuthenticatedEmployeesOrganization() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        HistoryRepository history = mock(HistoryRepository.class);
        Organization org = org(3L, "Acme");
        User employee = user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, org);
        when(users.findByEmailIgnoreCase(employee.email)).thenReturn(Optional.of(employee));
        when(tickets.save(any(Ticket.class))).thenAnswer(call -> {
            Ticket t = call.getArgument(0);
            t.id = 21L;
            return t;
        });
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(employee.email, null)
        );
        try {
            TicketDto result = controller(
                users,
                mock(OrganizationRepository.class),
                tickets,
                mock(CommentRepository.class),
                history,
                new BCryptPasswordEncoder()
            ).create(new TicketRequest("Printer offline", "Printer not responding", "Hardware", Priority.HIGH));
            assertEquals(21L, result.id());
            var saved = ArgumentCaptor.forClass(Ticket.class);
            verify(tickets).save(saved.capture());
            assertSame(org, saved.getValue().organization);
            assertEquals(org.id, saved.getValue().creator.organization.id);
            verify(history).save(any(TicketHistory.class));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void adminUserListOnlyQueriesTheirOwnOrganization() {
        UserRepository users = mock(UserRepository.class);
        Organization org = org(5L, "Admin Org");
        User admin = user(8L, "Admin", "admin@example.com", Role.ADMIN, org);
        when(users.findByEmailIgnoreCase(admin.email)).thenReturn(Optional.of(admin));
        when(users.findAllByOrganization_Id(org.id)).thenReturn(List.of(admin));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(admin.email, null)
        );
        try {
            assertEquals(
                1,
                controller(
                    users,
                    mock(OrganizationRepository.class),
                    mock(TicketRepository.class),
                    mock(CommentRepository.class),
                    mock(HistoryRepository.class),
                    new BCryptPasswordEncoder()
                ).userList(null, null).size()
            );
            verify(users).findAllByOrganization_Id(org.id);
            verify(users, never()).findAll();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void adminCannotAssignAnAgentFromAnotherOrganization() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization orgA = org(1L, "A");
        Organization orgB = org(2L, "B");
        User admin = user(8L, "Admin", "admin@example.com", Role.ADMIN, orgA);
        Ticket ticket = ticket(12L, orgA, user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, orgA), null);
        when(users.findByEmailIgnoreCase(admin.email)).thenReturn(Optional.of(admin));
        when(tickets.findDetailedByIdAndOrganizationId(12L, orgA.id)).thenReturn(Optional.of(ticket));
        when(users.findByIdAndOrganization_IdAndRoleAndActiveTrue(20L, orgA.id, Role.AGENT))
            .thenReturn(Optional.empty());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(admin.email, null)
        );
        try {
            assertEquals(
                HttpStatus.BAD_REQUEST,
                assertThrows(
                    ApiException.class,
                    () -> controller(
                        users,
                        mock(OrganizationRepository.class),
                        tickets,
                        mock(CommentRepository.class),
                        mock(HistoryRepository.class),
                        new BCryptPasswordEncoder()
                    ).assign(12L, 20L)
                ).status
            );
            verify(tickets, never()).save(any(Ticket.class));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void adminCannotChangeTicketStatus() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization org = org(1L, "Acme");
        User admin = user(8L, "Admin", "admin@example.com", Role.ADMIN, org);
        Ticket t = ticket(
            12L,
            org,
            user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, org),
            user(3L, "Ari", "ari@example.com", Role.AGENT, org)
        );
        when(users.findByEmailIgnoreCase(admin.email)).thenReturn(Optional.of(admin));
        when(tickets.findDetailedByIdAndOrganizationId(12L, org.id)).thenReturn(Optional.of(t));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(admin.email, null)
        );
        try {
            assertEquals(
                HttpStatus.FORBIDDEN,
                assertThrows(
                    ApiException.class,
                    () -> controller(
                        users,
                        mock(OrganizationRepository.class),
                        tickets,
                        mock(CommentRepository.class),
                        mock(HistoryRepository.class),
                        new BCryptPasswordEncoder()
                    ).status(12L, TicketStatus.IN_PROGRESS)
                ).status
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void assignedAgentCanChangeStatusWithinTheirOrganization() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        HistoryRepository history = mock(HistoryRepository.class);
        Organization org = org(1L, "Acme");
        User agent = user(3L, "Ari", "ari@example.com", Role.AGENT, org);
        Ticket t = ticket(12L, org, user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, org), agent);
        when(users.findByEmailIgnoreCase(agent.email)).thenReturn(Optional.of(agent));
        when(tickets.findDetailedByIdAndOrganizationId(12L, org.id)).thenReturn(Optional.of(t));
        when(tickets.save(any(Ticket.class))).thenAnswer(call -> call.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(agent.email, null)
        );
        try {
            assertEquals(
                TicketStatus.IN_PROGRESS,
                controller(
                    users,
                    mock(OrganizationRepository.class),
                    tickets,
                    mock(CommentRepository.class),
                    history,
                    new BCryptPasswordEncoder()
                ).status(12L, TicketStatus.IN_PROGRESS).status()
            );
            verify(history).save(any(TicketHistory.class));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void loginReturnsJwtForActiveUser() {
        UserRepository users = mock(UserRepository.class);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        User employee = user(4L, "Pat", "pat@example.com", Role.EMPLOYEE, org(1L, "Acme"));
        employee.password = encoder.encode("Strong-pass1!");
        when(users.findByEmailIgnoreCase(employee.email)).thenReturn(Optional.of(employee));
        JwtService jwt = mock(JwtService.class);
        when(jwt.issue(employee)).thenReturn("signed-token");
        AuthResponse result = controller(
            users,
            mock(OrganizationRepository.class),
            mock(TicketRepository.class),
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            encoder,
            jwt
        ).login(new LoginRequest(employee.email, "Strong-pass1!"));
        assertEquals("signed-token", result.token());
    }

    @Test
    void duplicateEmailRegistrationIsRejectedWithoutRevealingOtherOrganization() {
        UserRepository users = mock(UserRepository.class);
        OrganizationRepository orgs = mock(OrganizationRepository.class);
        Organization orgA = org(1L, "Org A");
        Organization orgB = org(2L, "Org B");
        when(orgs.findByRegistrationCodeAndActiveTrueAndRegistrationCodeActiveTrue("ORA-ABCDEFGHJK"))
            .thenReturn(Optional.of(orgA));
        when(users.findByEmailIgnoreCase("pat@example.com"))
            .thenReturn(Optional.of(user(9L, "Pat", "pat@example.com", Role.EMPLOYEE, orgB)));
        WorkDeskController controller = controller(
            users,
            orgs,
            mock(TicketRepository.class),
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder()
        );

        ApiException error = assertThrows(
            ApiException.class,
            () -> controller.register(new EmployeeRegistrationRequest(
                "Pat",
                "pat@example.com",
                "Strong-pass1!",
                "Strong-pass1!",
                "ORA-ABCDEFGHJK"
            ))
        );
        assertEquals(HttpStatus.BAD_REQUEST, error.status);
        assertFalse(error.getMessage().contains("Org B"));
        verify(users, never()).save(any(User.class));
    }

    @Test
    void employeeRegistrationDtoDoesNotAcceptRoleOrOrganizationId() {
        List<String> fields = Arrays.stream(EmployeeRegistrationRequest.class.getRecordComponents())
            .map(RecordComponent::getName)
            .toList();
        assertEquals(List.of("name", "email", "password", "confirmPassword", "organizationCode"), fields);
    }

    @Test
    void adminCannotViewOrModifyAnotherOrganizationsTickets() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization orgA = org(1L, "Org A");
        User adminA = user(8L, "Admin A", "admina@example.com", Role.ADMIN, orgA);
        when(users.findByEmailIgnoreCase(adminA.email)).thenReturn(Optional.of(adminA));
        when(tickets.findDetailedByIdAndOrganizationId(99L, orgA.id)).thenReturn(Optional.empty());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(adminA.email, null)
        );
        WorkDeskController c = controller(
            users,
            mock(OrganizationRepository.class),
            tickets,
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder()
        );
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> c.detail(99L)).status);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> c.assign(99L, 3L)).status);
    }

    @Test
    void adminCannotViewAnotherOrganizationsUserDetails() {
        UserRepository users = mock(UserRepository.class);
        Organization orgA = org(1L, "Org A");
        User adminA = user(8L, "Admin A", "admina@example.com", Role.ADMIN, orgA);
        User employeeA = user(15L, "Pat", "pat@example.com", Role.EMPLOYEE, orgA);
        when(users.findByEmailIgnoreCase(adminA.email)).thenReturn(Optional.of(adminA));
        when(users.findByIdAndOrganization_Id(15L, orgA.id)).thenReturn(Optional.of(employeeA));
        when(users.findByIdAndOrganization_Id(55L, orgA.id)).thenReturn(Optional.empty());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(adminA.email, null)
        );
        WorkDeskController c = controller(
            users,
            mock(OrganizationRepository.class),
            mock(TicketRepository.class),
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder()
        );
        assertEquals("pat@example.com", c.userDetail(15L).email());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> c.userDetail(55L)).status);
    }

    @Test
    void agentCannotAccessAnotherAgentsTicketOrAnotherOrganizationsTicket() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization orgA = org(1L, "Org A");
        User agentA = user(3L, "Ari", "ari@example.com", Role.AGENT, orgA);
        User agentB = user(4L, "Bo", "bo@example.com", Role.AGENT, orgA);
        Ticket agentBsTicket = ticket(12L, orgA, user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, orgA), agentB);
        when(users.findByEmailIgnoreCase(agentA.email)).thenReturn(Optional.of(agentA));
        when(tickets.findDetailedByIdAndOrganizationId(12L, orgA.id)).thenReturn(Optional.of(agentBsTicket));
        when(tickets.findDetailedByIdAndOrganizationId(99L, orgA.id)).thenReturn(Optional.empty());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(agentA.email, null)
        );
        WorkDeskController c = controller(
            users,
            mock(OrganizationRepository.class),
            tickets,
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder()
        );
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class, () -> c.detail(12L)).status);
        assertEquals(
            HttpStatus.FORBIDDEN,
            assertThrows(ApiException.class, () -> c.status(12L, TicketStatus.RESOLVED)).status
        );
        assertEquals(
            HttpStatus.FORBIDDEN,
            assertThrows(ApiException.class, () -> c.comment(12L, new CommentRequest("Checking"))).status
        );
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> c.detail(99L)).status);
    }

    @Test
    void crossOrganizationCommentsAreRejected() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        CommentRepository comments = mock(CommentRepository.class);
        Organization orgA = org(1L, "Org A");
        User adminA = user(8L, "Admin A", "admina@example.com", Role.ADMIN, orgA);
        when(users.findByEmailIgnoreCase(adminA.email)).thenReturn(Optional.of(adminA));
        when(tickets.findDetailedByIdAndOrganizationId(99L, orgA.id)).thenReturn(Optional.empty());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(adminA.email, null)
        );
        WorkDeskController c = controller(
            users,
            mock(OrganizationRepository.class),
            tickets,
            comments,
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder()
        );
        assertEquals(
            HttpStatus.NOT_FOUND,
            assertThrows(ApiException.class, () -> c.comment(99L, new CommentRequest("Cross-tenant probe"))).status
        );
        verify(comments, never()).save(any(TicketComment.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void dashboardAndChartsScopeQueriesToAdminsOrganization() {
        UserRepository users = mock(UserRepository.class);
        TicketRepository tickets = mock(TicketRepository.class);
        Organization orgA = org(1L, "Org A");
        User adminA = user(8L, "Admin A", "admina@example.com", Role.ADMIN, orgA);
        User agentA = user(3L, "Ari", "ari@example.com", Role.AGENT, orgA);
        Ticket openTicket = ticket(10L, orgA, user(1L, "Pat", "pat@example.com", Role.EMPLOYEE, orgA), agentA);
        when(users.findByEmailIgnoreCase(adminA.email)).thenReturn(Optional.of(adminA));
        when(tickets.findAll(any(Specification.class))).thenReturn(List.of(openTicket));
        when(tickets.findAllDetailedByOrganizationId(orgA.id)).thenReturn(List.of(openTicket));
        when(users.findAllByOrganization_Id(orgA.id)).thenReturn(List.of(adminA, agentA));
        when(users.countByOrganization_Id(orgA.id)).thenReturn(3L);
        when(users.countByOrganization_IdAndRole(orgA.id, Role.EMPLOYEE)).thenReturn(1L);
        when(users.countByOrganization_IdAndRole(orgA.id, Role.AGENT)).thenReturn(1L);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(adminA.email, null)
        );
        WorkDeskController c = controller(
            users,
            mock(OrganizationRepository.class),
            tickets,
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            new BCryptPasswordEncoder()
        );

        DashboardDto dash = c.dashboard();
        assertEquals(1L, dash.total());
        assertEquals(3L, dash.users());
        assertEquals(1L, dash.employees());
        assertEquals(1L, dash.agents());
        verify(users).countByOrganization_Id(orgA.id);
        verify(users, never()).count();

        Map<String, Object> charts = c.charts();
        assertTrue(charts.containsKey("workload"));
        verify(tickets).findAllDetailedByOrganizationId(orgA.id);
        verify(tickets, never()).findAll();
    }

    @Test
    void authenticatedUserCanChangeOwnPasswordWithValidCurrentPassword() {
        UserRepository users = mock(UserRepository.class);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        Organization org = org(1L, "Acme");
        User admin = user(8L, "Admin", "admin@acme.com", Role.ADMIN, org);
        admin.password = encoder.encode("Temp-pass1!");
        when(users.findByEmailIgnoreCase(admin.email)).thenReturn(Optional.of(admin));
        when(users.save(any(User.class))).thenAnswer(call -> call.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(admin.email, null)
        );
        WorkDeskController c = controller(
            users,
            mock(OrganizationRepository.class),
            mock(TicketRepository.class),
            mock(CommentRepository.class),
            mock(HistoryRepository.class),
            encoder
        );

        assertEquals(
            HttpStatus.BAD_REQUEST,
            assertThrows(
                ApiException.class,
                () -> c.changePassword(new ChangePasswordRequest("Wrong-pass1!", "New-Strong1!", "New-Strong1!"))
            ).status
        );
        assertEquals(
            HttpStatus.BAD_REQUEST,
            assertThrows(
                ApiException.class,
                () -> c.changePassword(new ChangePasswordRequest("Temp-pass1!", "New-Strong1!", "Mismatch1!"))
            ).status
        );
        assertEquals(
            HttpStatus.BAD_REQUEST,
            assertThrows(
                ApiException.class,
                () -> c.changePassword(new ChangePasswordRequest("Temp-pass1!", "Temp-pass1!", "Temp-pass1!"))
            ).status
        );

        Map<String, String> res = c.changePassword(
            new ChangePasswordRequest("Temp-pass1!", "New-Strong1!", "New-Strong1!")
        );
        assertEquals("Password updated successfully.", res.get("message"));
        assertTrue(encoder.matches("New-Strong1!", admin.password));
        verify(users, times(1)).save(admin);
    }

    private static WorkDeskController controller(
        UserRepository u,
        OrganizationRepository o,
        TicketRepository t,
        CommentRepository c,
        HistoryRepository h,
        BCryptPasswordEncoder p
    ) {
        return controller(u, o, t, c, h, p, mock(JwtService.class));
    }

    private static WorkDeskController controller(
        UserRepository u,
        OrganizationRepository o,
        TicketRepository t,
        CommentRepository c,
        HistoryRepository h,
        BCryptPasswordEncoder p,
        JwtService j
    ) {
        return new WorkDeskController(u, o, t, c, h, p, j);
    }

    private static Organization org(long id, String name) {
        Organization o = new Organization(name, (name + "ORG").substring(0, 3).toUpperCase() + "-CODE");
        o.id = id;
        return o;
    }

    private static User user(long id, String name, String email, Role role, Organization org) {
        User u = new User(name, email, "hashed", role, org);
        u.id = id;
        return u;
    }

    private static Ticket ticket(long id, Organization org, User creator, User agent) {
        Ticket t = new Ticket();
        t.id = id;
        t.organization = org;
        t.creator = creator;
        t.agent = agent;
        t.title = "Ticket";
        t.description = "Description";
        t.category = "Hardware";
        t.priority = Priority.MEDIUM;
        t.status = TicketStatus.OPEN;
        return t;
    }
}
