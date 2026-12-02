package com.workdesk;

import jakarta.persistence.*;
import java.time.Instant;

enum Role {
    EMPLOYEE, AGENT, ADMIN
}

enum Priority {
    LOW, MEDIUM, HIGH, CRITICAL
}

enum TicketStatus {
    OPEN, IN_PROGRESS, ON_HOLD, RESOLVED, CLOSED
}

@Entity
@Table(name = "organizations")
class Organization {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false, unique = true, length = 160)
    String name;

    @Column(name = "registration_code", nullable = false, unique = true, length = 32)
    String registrationCode;

    @Column(name = "registration_code_active", nullable = false)
    boolean registrationCodeActive = true;

    @Column(nullable = false)
    boolean active = true;

    @Column(name = "created_at", nullable = false)
    Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt = Instant.now();

    protected Organization() {}

    Organization(String name, String code) {
        this.name = name;
        this.registrationCode = code;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}

@Entity
@Table(name = "users")
class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false, length = 100)
    String name;

    @Column(nullable = false, unique = true, length = 180)
    String email;

    @Column(nullable = false)
    String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    Role role;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "organization_id", nullable = false)
    Organization organization;

    @Column(nullable = false)
    boolean active = true;

    @Column(name = "created_at", nullable = false)
    Instant createdAt = Instant.now();

    protected User() {}

    User(String name, String email, String password, Role role) {
        this(name, email, password, role, null);
    }

    User(String name, String email, String password, Role role, Organization organization) {
        this.name = name;
        this.email = email;
        this.password = password;
        this.role = role;
        this.organization = organization;
    }
}

@Entity
@Table(name = "tickets")
class Ticket {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false, length = 160)
    String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    String description;

    @Column(nullable = false, length = 80)
    String category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", nullable = false)
    Organization organization;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    TicketStatus status = TicketStatus.OPEN;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "creator_id", nullable = false)
    User creator;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agent_id")
    User agent;

    @Column(name = "created_at", nullable = false)
    Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt = Instant.now();

    @Column(name = "resolved_at")
    Instant resolvedAt;

    protected Ticket() {}
}

@Entity
@Table(name = "comments")
class TicketComment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id", nullable = false)
    Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false)
    User author;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", nullable = false)
    Organization organization;

    @Column(nullable = false, columnDefinition = "TEXT")
    String body;

    @Column(name = "created_at", nullable = false)
    Instant createdAt = Instant.now();

    protected TicketComment() {}
}

@Entity
@Table(name = "ticket_history")
class TicketHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id", nullable = false)
    Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false)
    User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", nullable = false)
    Organization organization;

    @Column(nullable = false, length = 40)
    String action;

    @Column(nullable = false, length = 500)
    String details;

    @Column(name = "created_at", nullable = false)
    Instant createdAt = Instant.now();

    protected TicketHistory() {}
}
