package com.workdesk;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api")
@Tag(
    name = "WorkDesk Operations",
    description = "Authentication, tickets, comments, user management, and tenant-scoped dashboards"
)
class WorkDeskController {
    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final TicketRepository tickets;
    private final CommentRepository comments;
    private final HistoryRepository history;
    private final PasswordEncoder passwords;
    private final JwtService jwt;

    WorkDeskController(
        UserRepository u,
        OrganizationRepository o,
        TicketRepository t,
        CommentRepository c,
        HistoryRepository h,
        PasswordEncoder p,
        JwtService j
    ) {
        users = u;
        organizations = o;
        tickets = t;
        comments = c;
        history = h;
        passwords = p;
        jwt = j;
    }

    private User me() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = users.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in."));
        if (!user.active || user.organization == null || !user.organization.active) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in.");
        }
        return user;
    }

    private UserDto dto(User u) {
        return u == null ? null : new UserDto(u.id, u.name, u.email, u.role.name(), u.active, u.createdAt);
    }

    private TicketDto dto(Ticket t) {
        return new TicketDto(
            t.id,
            t.title,
            t.description,
            t.category,
            t.priority,
            t.status,
            dto(t.creator),
            dto(t.agent),
            t.createdAt,
            t.updatedAt,
            t.resolvedAt
        );
    }

    private void canView(Ticket t, User u) {
        if (!t.organization.id.equals(u.organization.id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Ticket not found.");
        }
        if (u.role == Role.ADMIN) {
            return;
        }
        if (u.role == Role.EMPLOYEE && u.id.equals(t.creator.id)) {
            return;
        }
        if (u.role == Role.AGENT && t.agent != null && u.id.equals(t.agent.id)) {
            return;
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "You cannot access this ticket.");
    }

    private Ticket getTicket(long id, User u) {
        return tickets.findDetailedByIdAndOrganizationId(id, u.organization.id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Ticket not found."));
    }

    private void log(Ticket t, User u, String action, String details) {
        TicketHistory h = new TicketHistory();
        h.ticket = t;
        h.actor = u;
        h.organization = t.organization;
        h.action = action;
        h.details = details;
        history.save(h);
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Operation(
        summary = "Register employee with organization code",
        description = "Creates an EMPLOYEE account associated with the active organization matching the provided registration code."
    )
    UserDto register(@Valid @RequestBody EmployeeRegistrationRequest r) {
        if (!r.password().equals(r.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Passwords do not match.");
        }
        Organization o = organizations
            .findByRegistrationCodeAndActiveTrueAndRegistrationCodeActiveTrue(
                r.organizationCode().trim().toUpperCase(Locale.ROOT)
            )
            .orElseThrow(() -> new ApiException(
                HttpStatus.BAD_REQUEST,
                "The organization registration code is invalid or inactive."
            ));
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        if (users.findByEmailIgnoreCase(email).isPresent()) {
            throw new ApiException(
                HttpStatus.BAD_REQUEST,
                "The account or organization could not be created with those details."
            );
        }
        User u = new User(r.name().trim(), email, passwords.encode(r.password()), Role.EMPLOYEE, o);
        return dto(users.save(u));
    }

    @PostMapping("/auth/login")
    @Operation(
        summary = "Sign in",
        description = "Authenticates an active user in an active organization and returns a JWT token."
    )
    AuthResponse login(@Valid @RequestBody LoginRequest r) {
        User u = users.findByEmailIgnoreCase(r.email())
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Email or password is incorrect."));
        if (!u.active || u.organization == null || !u.organization.active
            || !passwords.matches(r.password(), u.password)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Email or password is incorrect.");
        }
        return new AuthResponse(jwt.issue(u), dto(u));
    }

    @GetMapping("/auth/me")
    @Operation(summary = "Get current authenticated user")
    UserDto current() {
        return dto(me());
    }

    @PostMapping("/auth/logout")
    @Operation(summary = "Sign out")
    Map<String, String> logout() {
        return Map.of("message", "Signed out. Remove the stored token from this browser.");
    }

    @PutMapping("/profile")
    @Transactional
    @Operation(summary = "Update current user profile")
    AuthResponse updateProfile(@Valid @RequestBody ProfileUpdateRequest request) {
        User user = me();
        if (!passwords.matches(request.currentPassword(), user.password)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Current password is incorrect.");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        Long userId = user.id;
        users.findByEmailIgnoreCase(email)
            .filter(existing -> !existing.id.equals(userId))
            .ifPresent(existing -> {
                throw new ApiException(HttpStatus.CONFLICT, "That email address is already in use.");
            });
        user.name = request.name().trim();
        user.email = email;
        user = users.save(user);
        return new AuthResponse(jwt.issue(user), dto(user));
    }

    @PutMapping("/profile/password")
    @Transactional
    @Operation(
        summary = "Change current user password",
        description = "Verifies the current password, validates the new password and confirmation, and saves the new BCrypt hash."
    )
    Map<String, String> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        User user = me();
        if (!passwords.matches(request.currentPassword(), user.password)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Current password is incorrect.");
        }
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "New passwords do not match.");
        }
        if (passwords.matches(request.newPassword(), user.password)) {
            throw new ApiException(
                HttpStatus.BAD_REQUEST,
                "New password must be different from your current password."
            );
        }
        user.password = passwords.encode(request.newPassword());
        users.save(user);
        return Map.of("message", "Password updated successfully.");
    }

    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Operation(
        summary = "Create ticket",
        description = "Allows an employee to create a ticket inside their own organization."
    )
    TicketDto create(@Valid @RequestBody TicketRequest r) {
        User u = me();
        if (u.role != Role.EMPLOYEE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only employees can create support tickets.");
        }
        Ticket t = new Ticket();
        t.organization = u.organization;
        t.creator = u;
        t.title = r.title().trim();
        t.description = r.description().trim();
        t.category = r.category().trim();
        t.priority = r.priority();
        t = tickets.save(t);
        log(t, u, "CREATED", "Ticket created");
        return dto(t);
    }

    @GetMapping("/tickets")
    @Transactional(readOnly = true)
    @Operation(
        summary = "List organization tickets",
        description = "Lists role-scoped tickets belonging to the authenticated user's organization with search, filter, sort, and pagination."
    )
    Page<TicketDto> list(
        @RequestParam(required = false) String search,
        @RequestParam(required = false) TicketStatus status,
        @RequestParam(required = false) Priority priority,
        @RequestParam(required = false) String category,
        @RequestParam(required = false) Long assignedAgent,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size,
        @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        User u = me();
        int safeSize = Math.max(1, Math.min(size, 50));
        String[] s = sort.split(",");
        String field = Set.of("createdAt", "updatedAt", "priority", "status", "id").contains(s[0])
            ? s[0]
            : "createdAt";
        Sort order = Sort.by(
            s.length > 1 && s[1].equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC,
            field
        );

        Specification<Ticket> spec = (r, q, cb) -> cb.equal(r.get("organization").get("id"), u.organization.id);
        if (u.role == Role.EMPLOYEE) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("creator").get("id"), u.id));
        }
        if (u.role == Role.AGENT) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("agent").get("id"), u.id));
        }
        if (status != null) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("status"), status));
        }
        if (priority != null) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("priority"), priority));
        }
        if (category != null && !category.isBlank()) {
            spec = spec.and((r, q, cb) -> cb.equal(cb.lower(r.get("category")), category.toLowerCase()));
        }
        if (assignedAgent != null && u.role == Role.ADMIN) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("agent").get("id"), assignedAgent));
        }
        if (search != null && !search.isBlank()) {
            spec = spec.and((r, q, cb) -> cb.or(
                cb.like(cb.lower(r.get("title")), "%" + search.toLowerCase() + "%"),
                cb.equal(r.get("id").as(String.class), search.replace("#", ""))
            ));
        }

        return tickets.findAll(spec, PageRequest.of(Math.max(0, page), safeSize, order)).map(this::dto);
    }

    @GetMapping("/tickets/{id}")
    @Transactional(readOnly = true)
    @Operation(summary = "Get ticket details, comments, and history")
    TicketDetail detail(@PathVariable long id) {
        User u = me();
        Ticket t = getTicket(id, u);
        canView(t, u);
        return new TicketDetail(
            dto(t),
            comments.findByTicket_IdAndOrganization_IdOrderByCreatedAtAsc(id, u.organization.id)
                .stream()
                .map(c -> new CommentDto(c.id, c.body, dto(c.author), c.createdAt))
                .toList(),
            history.findByTicket_IdAndOrganization_IdOrderByCreatedAtAsc(id, u.organization.id)
                .stream()
                .map(h -> new HistoryDto(h.id, h.action, h.details, dto(h.actor), h.createdAt))
                .toList()
        );
    }

    @PostMapping("/tickets/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Operation(summary = "Add comment to an authorized ticket")
    CommentDto comment(@PathVariable long id, @Valid @RequestBody CommentRequest r) {
        User u = me();
        Ticket t = getTicket(id, u);
        canView(t, u);
        TicketComment c = new TicketComment();
        c.ticket = t;
        c.author = u;
        c.organization = u.organization;
        c.body = r.body().trim();
        t.updatedAt = Instant.now();
        tickets.save(t);
        return new CommentDto((c = comments.save(c)).id, c.body, dto(u), c.createdAt);
    }

    @PutMapping("/tickets/{id}")
    @Transactional
    @Operation(summary = "Edit an open employee ticket")
    TicketDto edit(@PathVariable long id, @Valid @RequestBody TicketRequest r) {
        User u = me();
        Ticket t = getTicket(id, u);
        if (u.role != Role.EMPLOYEE || !t.creator.id.equals(u.id) || t.status != TicketStatus.OPEN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only your open tickets can be edited.");
        }
        t.title = r.title().trim();
        t.description = r.description().trim();
        t.category = r.category().trim();
        t.priority = r.priority();
        t.updatedAt = Instant.now();
        return dto(tickets.save(t));
    }

    @DeleteMapping("/tickets/{id}")
    @Transactional
    @Operation(summary = "Cancel an open employee ticket")
    Map<String, String> cancel(@PathVariable long id) {
        User u = me();
        Ticket t = getTicket(id, u);
        if (u.role != Role.EMPLOYEE || !t.creator.id.equals(u.id) || t.status != TicketStatus.OPEN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only your open tickets can be cancelled.");
        }
        t.status = TicketStatus.CLOSED;
        t.updatedAt = Instant.now();
        log(t, u, "CLOSED", "Cancelled by employee");
        tickets.save(t);
        return Map.of("message", "Ticket cancelled.");
    }

    @PatchMapping("/tickets/{id}/assignment")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @Operation(summary = "Assign or unassign an active same-organization agent")
    TicketDto assign(@PathVariable long id, @RequestParam(required = false) Long agentId) {
        User actor = me();
        Ticket t = getTicket(id, actor);
        User agent = agentId == null
            ? null
            : users.findByIdAndOrganization_IdAndRoleAndActiveTrue(agentId, actor.organization.id, Role.AGENT)
                .orElseThrow(() -> new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Select an active agent in your organization."
                ));
        t.agent = agent;
        t.updatedAt = Instant.now();
        log(t, actor, "ASSIGNED", agent == null ? "Assignment removed" : "Assigned to " + agent.name);
        return dto(tickets.save(t));
    }

    @PatchMapping("/tickets/{id}/status")
    @Transactional
    @Operation(summary = "Update assigned ticket status")
    TicketDto status(@PathVariable long id, @RequestParam TicketStatus status) {
        User u = me();
        Ticket t = getTicket(id, u);
        if (u.role != Role.AGENT || t.agent == null || !t.agent.id.equals(u.id)) {
            throw new ApiException(
                HttpStatus.FORBIDDEN,
                "Only the agent assigned to this ticket can change its status."
            );
        }
        TicketStatus old = t.status;
        t.status = status;
        t.updatedAt = Instant.now();
        t.resolvedAt = status == TicketStatus.RESOLVED ? Instant.now() : null;
        log(t, u, "STATUS_CHANGED", old + " → " + status);
        return dto(tickets.save(t));
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(summary = "List or search users in current organization")
    List<UserDto> userList(@RequestParam(required = false) String search, @RequestParam(required = false) Role role) {
        Long org = me().organization.id;
        return users.findAllByOrganization_Id(org)
            .stream()
            .filter(u -> search == null
                || u.name.toLowerCase().contains(search.toLowerCase())
                || u.email.toLowerCase().contains(search.toLowerCase()))
            .filter(u -> role == null || u.role == role)
            .map(this::dto)
            .toList();
    }

    @GetMapping("/users/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(summary = "Get user details in current organization")
    UserDto userDetail(@PathVariable long id) {
        Long org = me().organization.id;
        return dto(users.findByIdAndOrganization_Id(id, org)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found.")));
    }

    @PostMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Operation(summary = "Create agent in current organization")
    UserDto createAgent(@Valid @RequestBody RegisterRequest r) {
        return createManagedUser(r, Role.AGENT);
    }

    @PostMapping("/users/agents")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Operation(summary = "Create agent account in current organization")
    UserDto createAgentAccount(@Valid @RequestBody RegisterRequest r) {
        return createManagedUser(r, Role.AGENT);
    }

    @PostMapping("/users/admins")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Operation(summary = "Create additional admin in current organization")
    UserDto createAdmin(@Valid @RequestBody RegisterRequest r) {
        return createManagedUser(r, Role.ADMIN);
    }

    private UserDto createManagedUser(RegisterRequest r, Role role) {
        User actor = me();
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        if (users.findByEmailIgnoreCase(email).isPresent()) {
            throw new ApiException(
                HttpStatus.BAD_REQUEST,
                "The account or organization could not be created with those details."
            );
        }
        return dto(users.save(
            new User(r.name().trim(), email, passwords.encode(r.password()), role, actor.organization)
        ));
    }

    @PatchMapping("/users/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @Operation(summary = "Activate or deactivate a same-organization user")
    UserDto active(@PathVariable long id, @RequestParam boolean active) {
        User admin = me();
        User u = users.findByIdAndOrganization_Id(id, admin.organization.id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found."));
        if (!active && u.id.equals(admin.id)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "You cannot deactivate your own account.");
        }
        u.active = active;
        return dto(users.save(u));
    }

    @GetMapping("/dashboard")
    @Transactional(readOnly = true)
    @Operation(summary = "Get organization- and role-scoped dashboard summary")
    DashboardDto dashboard() {
        User u = me();
        Specification<Ticket> scope = (r, q, cb) -> cb.equal(r.get("organization").get("id"), u.organization.id);
        if (u.role == Role.EMPLOYEE) {
            scope = scope.and((r, q, cb) -> cb.equal(r.get("creator").get("id"), u.id));
        }
        if (u.role == Role.AGENT) {
            scope = scope.and((r, q, cb) -> cb.equal(r.get("agent").get("id"), u.id));
        }
        List<Ticket> all = tickets.findAll(scope);
        boolean admin = u.role == Role.ADMIN;
        return new DashboardDto(
            all.size(),
            count(all, TicketStatus.OPEN),
            count(all, TicketStatus.IN_PROGRESS),
            count(all, TicketStatus.RESOLVED),
            all.stream().filter(t -> t.priority == Priority.HIGH || t.priority == Priority.CRITICAL).count(),
            admin ? users.countByOrganization_Id(u.organization.id) : 0,
            admin ? users.countByOrganization_IdAndRole(u.organization.id, Role.EMPLOYEE) : 0,
            admin ? users.countByOrganization_IdAndRole(u.organization.id, Role.AGENT) : 0,
            all.stream()
                .sorted(Comparator.comparing((Ticket t) -> t.updatedAt).reversed())
                .limit(8)
                .map(this::dto)
                .toList()
        );
    }

    private long count(List<Ticket> list, TicketStatus s) {
        return list.stream().filter(t -> t.status == s).count();
    }

    @GetMapping("/agents/workload")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(summary = "Get workload summary for same-organization agents")
    Map<String, Object> workload() {
        Long org = me().organization.id;
        List<Ticket> all = tickets.findAllDetailedByOrganizationId(org);
        List<Map<String, Object>> result = users.findAllByOrganization_Id(org)
            .stream()
            .filter(u -> u.role == Role.AGENT)
            .map(u -> Map.<String, Object>of(
                "agent", dto(u),
                "assigned", all.stream()
                    .filter(t -> t.agent != null
                        && t.agent.id.equals(u.id)
                        && t.status != TicketStatus.RESOLVED
                        && t.status != TicketStatus.CLOSED)
                    .count(),
                "resolved", all.stream()
                    .filter(t -> t.agent != null
                        && t.agent.id.equals(u.id)
                        && t.status == TicketStatus.RESOLVED)
                    .count()
            ))
            .toList();
        return Map.of("agents", result);
    }

    @GetMapping("/dashboard/charts")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(summary = "Get organization-scoped chart metrics for admin dashboard")
    Map<String, Object> charts() {
        Long org = me().organization.id;
        List<Ticket> all = tickets.findAllDetailedByOrganizationId(org);
        List<Map<String, Object>> workload = users.findAllByOrganization_Id(org)
            .stream()
            .filter(u -> u.role == Role.AGENT)
            .map(u -> Map.<String, Object>of(
                "name", u.name,
                "assigned", all.stream()
                    .filter(t -> t.agent != null
                        && t.agent.id.equals(u.id)
                        && t.status != TicketStatus.RESOLVED
                        && t.status != TicketStatus.CLOSED)
                    .count(),
                "resolved", all.stream()
                    .filter(t -> t.agent != null
                        && t.agent.id.equals(u.id)
                        && t.status == TicketStatus.RESOLVED)
                    .count()
            ))
            .toList();
        return Map.of(
            "byStatus", Arrays.stream(TicketStatus.values())
                .map(s -> Map.<String, Object>of(
                    "name", s.name(),
                    "value", all.stream().filter(t -> t.status == s).count()
                ))
                .toList(),
            "byPriority", Arrays.stream(Priority.values())
                .map(p -> Map.<String, Object>of(
                    "name", p.name(),
                    "value", all.stream().filter(t -> t.priority == p).count()
                ))
                .toList(),
            "workload", workload
        );
    }
}
