package com.workdesk;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

record RegisterRequest(
    @NotBlank @Size(max = 100) String name,
    @Email @NotBlank String email,
    @NotBlank
    @Size(min = 8)
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,}$",
        message = "Password must include uppercase, lowercase, a number, a special character, and at least 8 characters."
    )
    String password
) {}

record InitialAdminSetupRequest(
    @NotBlank @Size(max = 100) String name,
    @Email @NotBlank String email,
    @NotBlank @Size(max = 160) String organizationName,
    @NotBlank
    @Size(min = 8)
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,}$",
        message = "Password must include uppercase, lowercase, a number, a special character, and at least 8 characters."
    )
    String password,
    @NotBlank @Size(max = 256) String setupKey
) {}

record PublicOrganizationRegistrationRequest(
    @NotBlank @Size(min = 2, max = 160) String organizationName,
    @NotBlank @Size(min = 2, max = 100) String adminName,
    @Email @NotBlank @Size(max = 180) String adminEmail,
    @NotBlank
    @Size(min = 8, max = 128)
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,}$",
        message = "Password must include uppercase, lowercase, a number, a special character, and at least 8 characters."
    )
    String password,
    @NotBlank @Size(min = 8, max = 128) String confirmPassword
) {}

record EmployeeRegistrationRequest(
    @NotBlank @Size(max = 100) String name,
    @Email @NotBlank String email,
    @NotBlank
    @Size(min = 8)
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,}$",
        message = "Password must include uppercase, lowercase, a number, a special character, and at least 8 characters."
    )
    String password,
    @NotBlank String confirmPassword,
    @NotBlank String organizationCode
) {}

record InitialAdminResponse(String token, UserDto user, OrganizationDto organization) {}

record OrganizationDto(
    Long id,
    String name,
    String registrationCode,
    boolean registrationCodeActive,
    boolean active,
    Instant createdAt,
    long employees,
    long agents,
    long tickets
) {}

record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}

record ProfileUpdateRequest(
    @NotBlank @Size(max = 100) String name,
    @Email @NotBlank String email,
    @NotBlank String currentPassword
) {}

record ChangePasswordRequest(
    @NotBlank String currentPassword,
    @NotBlank
    @Size(min = 8)
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,}$",
        message = "Password must include uppercase, lowercase, a number, a special character, and at least 8 characters."
    )
    String newPassword,
    @NotBlank String confirmPassword
) {}

record UserDto(Long id, String name, String email, String role, boolean active, Instant createdAt) {}

record AuthResponse(String token, UserDto user) {}

record TicketRequest(
    @NotBlank @Size(max = 160) String title,
    @NotBlank String description,
    @NotBlank @Size(max = 80) String category,
    @NotNull Priority priority
) {}

record CommentRequest(@NotBlank @Size(max = 5000) String body) {}

record TicketDto(
    Long id,
    String title,
    String description,
    String category,
    Priority priority,
    TicketStatus status,
    UserDto creator,
    UserDto agent,
    Instant createdAt,
    Instant updatedAt,
    Instant resolvedAt
) {}

record CommentDto(Long id, String body, UserDto author, Instant createdAt) {}

record HistoryDto(Long id, String action, String details, UserDto actor, Instant createdAt) {}

record TicketDetail(TicketDto ticket, List<CommentDto> comments, List<HistoryDto> history) {}

record DashboardDto(
    long total,
    long open,
    long inProgress,
    long resolved,
    long highPriority,
    long users,
    long employees,
    long agents,
    List<TicketDto> recent
) {}

class ApiException extends RuntimeException {
    final org.springframework.http.HttpStatus status;

    ApiException(org.springframework.http.HttpStatus s, String m) {
        super(m);
        status = s;
    }
}
