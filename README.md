# WorkDesk

WorkDesk is a full-stack, multi-tenant IT help desk platform built with Spring Boot 3.4 (Java 21), MySQL 8, Flyway, and React (Vite). Multiple independent organizations can run on a single deployment while keeping their administrators, support agents, employees, tickets, comments, ticket history, and dashboard analytics strictly isolated.

---

## Table of Contents

- [Features](#features)
- [Roles and Capabilities](#roles-and-capabilities)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Architecture and Multi-Tenant Security](#architecture-and-multi-tenant-security)
- [Database Schema and Migrations](#database-schema-and-migrations)
- [Frontend Routes](#frontend-routes)
- [API Reference](#api-reference)
- [Environment Variables](#environment-variables)
- [Run Locally](#run-locally)
- [Tests and Production Builds](#tests-and-production-builds)
- [Deployment](#deployment)
- [GitHub Setup](#github-setup)

---

## Features

- **Multi-Tenant Organization Isolation**: Every user, ticket, comment, ticket history entry, and dashboard metric belongs to a single `Organization`. The backend derives organization membership from the authenticated user—never from client-supplied IDs.
- **Public Organization Registration (`/register-organization`)**: Visitors can click **Create a New Organization** on the login page to register their company and become its first `ADMIN` without needing `ADMIN_SETUP_KEY`. Creation runs in a single database transaction, generates a unique employee registration code (`XXX-XXXXXXXXXX`), issues a JWT, redirects to the Admin dashboard, and is protected by per-IP rate limiting.
- **Operator Organization Setup (`/setup`)**: Optional private onboarding endpoint using `ADMIN_SETUP_KEY` (constant-time comparison) is preserved for operator-assisted setup.
- **Organization Registration Code Management**: Administrators can view, copy, regenerate (rotate), activate, or deactivate their organization's employee registration code from the dashboard.
- **Controlled Employee Sign-Up (`/register`)**: Public registration validates an active organization registration code and always assigns the `EMPLOYEE` role in that organization. Duplicate emails are rejected without revealing whether an address belongs to another organization.
- **Multi-Admin User Management (`/users`) & Profile Security (`/profile`)**: An organization can have multiple `ADMIN` accounts. Existing administrators can list, search, and filter members, inspect member details, create additional `ADMIN` and `AGENT` accounts within their organization, and activate or deactivate accounts (excluding their own). All administrators have organization-scoped administrative access. Authenticated users can update their profile and change their password (`PUT /api/profile/password`).
- **Full Ticket Lifecycle**:
  - Employees create, view, edit (while `OPEN`), cancel (`CLOSED` while `OPEN`), and comment on their own tickets.
  - Administrators oversee all organization tickets, filter/search/sort/paginate, assign or unassign active same-organization agents, and comment.
  - Agents view tickets assigned to them, update ticket statuses (`OPEN`, `IN_PROGRESS`, `ON_HOLD`, `RESOLVED`, `CLOSED`), and comment.
  - Every status change, assignment, creation, and cancellation is recorded in `ticket_history`.
- **Role-Aware Dashboards & Charts**: Organization- and role-scoped KPI cards, recent ticket table, and (for admins) Recharts visualizations for status distribution, priority distribution, and per-agent workload.
- **Authentication & Validation**: BCrypt password hashing, stateless JWT authentication, strict password complexity rules (8+ characters with uppercase, lowercase, digit, and special character), DTO validation, and OpenAPI/Swagger UI documentation.

### Getting Started as a New Organization

1. Open the application and choose **Create a New Organization** on the login page.
2. Enter the organization details and the first Admin account details. No setup key is required.
3. After successful registration, the first Admin is signed in and can share the generated organization registration code with employees.
4. From the user management page, an Admin can create additional Admin and Agent accounts for the same organization.
5. Employees use the organization's active registration code to create their own accounts.

The private `ADMIN_SETUP_KEY` is reserved for operator-assisted setup and is not part of the public organization registration flow.

---

## Roles and Capabilities

| Capability | Employee | Agent | Admin |
| --- | --- | --- | --- |
| Register via organization code (`/register`) | Yes | — | — |
| Create, edit (`OPEN`), and cancel (`OPEN`) own tickets | Yes | — | — |
| View & comment on tickets | Own tickets | Assigned tickets | All org tickets |
| Update assigned ticket status | — | Assigned tickets | — |
| Assign / unassign agents on org tickets | — | — | Yes |
| View org dashboard & charts (`/dashboard/charts`) | — | — | Yes |
| Manage org registration code & org members | — | — | Yes (all org admins) |
| Create additional Admins and Agents | — | — | Yes (all org admins) |
| Update own profile (name & email with password check) | Yes | Yes | Yes |

---

## Tech Stack

- **Backend (`backend/`)**: Java 21, Spring Boot 3.4.5, Spring Web, Spring Security, Spring Data JPA (Hibernate `ddl-auto: validate`), Bean Validation, Flyway (`flyway-core` + `flyway-mysql`), MySQL Connector/J, `jjwt` 0.12.6, `springdoc-openapi-starter-webmvc-ui` 2.8.6.
- **Frontend (`frontend/`)**: React 18, Vite 6, React Router DOM 6, Axios, Tailwind CSS 3, Lucide React icons, Recharts 2.
- **Database & Hosting**: MySQL 8 / TiDB Cloud, Render (`backend/Dockerfile`), and Vercel SPA rewrite config (`frontend/vercel.json`).

---

## Project Structure

```text
WorkDesk/
├── .env.example                       # Template environment variables
├── .mvn/settings.xml                  # Local Maven repository configuration (.m2/repository)
├── README.md
├── backend/
│   ├── Dockerfile                     # Multi-stage Maven + Temurin 21 JRE image for Render
│   ├── pom.xml                        # Spring Boot & dependency configuration
│   └── src/
│       ├── main/
│       │   ├── java/com/workdesk/
│       │   │   ├── WorkDeskApplication.java         # Spring Boot entrypoint + /actuator/health
│       │   │   ├── Model.java                       # JPA entities & enums (Organization, User, Ticket, TicketComment, TicketHistory)
│       │   │   ├── Repositories.java                # Spring Data JPA repositories with org-scoped queries
│       │   │   ├── Api.java                         # Request/response DTO records & ApiException
│       │   │   ├── SecurityConfig.java              # JwtService, JwtFilter, SecurityFilterChain, OpenAPI config, ApiErrors
│       │   │   ├── OrganizationOnboardingService.java # Transactional org+admin onboarding & IP rate limiter
│       │   │   ├── AdminSetupController.java        # /api/auth/register-organization, /setup-status & /setup-admin
│       │   │   ├── OrganizationController.java      # /api/organization/** & SecureRandom code generator
│       │   │   └── WorkDeskController.java          # Auth, profile, tickets, comments, users, dashboards
│       │   └── resources/
│       │       ├── application.yml              # .env import, datasource, Flyway, JWT, CORS, Swagger path
│       │       └── db/migration/
│       │           ├── V1__initial_schema.sql
│       │           ├── V2__admin_setup_state.sql
│       │           ├── V3__organization_admin_setup.sql
│       │           └── V4__multi_tenant_organizations.sql
│       └── test/java/com/workdesk/
│           ├── AdminSetupControllerTest.java
│           ├── OrganizationControllerTest.java
│           ├── PublicOrganizationRegistrationTest.java
│           └── WorkDeskControllerTest.java
└── frontend/
    ├── vercel.json                    # SPA rewrite routing for Vercel
    ├── package.json
    ├── vite.config.js
    ├── index.html
    └── src/
        ├── main.jsx                   # React root & BrowserRouter
        ├── App.jsx                    # Auth flows, layout shell, dashboards, tickets, profile, users
        ├── DashboardCharts.jsx        # Lazy-loaded Recharts status/priority/workload panels
        ├── style.css                  # Base layout & responsive styles
        └── modern.css                 # Dark aurora theme, glass panels, modal & typography polish
```

Note on backend layering: the codebase keeps entities, repositories, DTOs, security, and controllers concise in `com.workdesk`, with `OrganizationOnboardingService` handling transactional organization + initial Admin creation and per-IP rate limiting. Each organization may have multiple Admin users; authorized Admins can create additional Admin and Agent accounts within their own organization. DTO records ensure password hashes and persistence entities are never serialized in responses.

---

## Architecture and Multi-Tenant Security

1. **Stateless JWT Authentication (`SecurityConfig.java`)**:
   - `JwtService` signs HS256 JWTs with `JWT_SECRET` (minimum 32 UTF-8 bytes) valid for 24 hours.
   - `JwtFilter` parses the `Authorization: Bearer <token>` header, loads the user by email, and grants authentication only if `user.active` and `user.organization.active` are both `true`.
   - Public routes are restricted to `/api/auth/**`, `/actuator/health`, `/v3/api-docs/**`, `/swagger-ui/**`, and `/swagger-ui.html`. All other endpoints require authentication and role/ownership checks.
2. **Transactional & Rate-Limited Organization Onboarding (`OrganizationOnboardingService.java`, `AdminSetupController.java`)**:
   - `POST /api/auth/register-organization` allows public visitors to create a new organization and its first `ADMIN` without `ADMIN_SETUP_KEY`, enforcing password confirmation, normalized unique email/org checks, DTO field isolation (no client-supplied `role` or `organizationId`), and per-IP sliding-window rate limiting (`RegistrationRateLimiter`, `429 Too Many Requests`). The newly created Admin is signed in automatically and receives the organization's registration code.
   - `POST /api/auth/setup-admin` remains available for operator-assisted onboarding using constant-time `ADMIN_SETUP_KEY` validation (`MessageDigest.isEqual`).
   - Both endpoints share `OrganizationOnboardingService.createOrganizationWithAdmin`, executing inside a `synchronized` block wrapping a `TransactionTemplate` transaction so organization and admin creation either both commit or both roll back cleanly.
3. **Secure Registration Codes (`OrganizationController.java`)**:
   - `OrganizationRegistrationCodeGenerator` uses `java.security.SecureRandom` with an unambiguous alphabet (`ABCDEFGHJKLMNPQRSTUVWXYZ23456789`) to produce `XXX-XXXXXXXXXX` codes and verifies uniqueness against the database.
4. **Tenant & Role Isolation (`WorkDeskController.java`, `Repositories.java`)**:
   - Controllers resolve the current user (`me()` / `currentAdmin()`) from `SecurityContextHolder` and enforce `user.active` and `user.organization.active`.
   - Multiple users may hold the `ADMIN` role in the same organization. Admin-only operations are available to authorized Admins and remain scoped to their own organization; Admins can create additional Admins and Agents.
   - Ticket reads, comments, edits, cancellations, assignments, status updates, user listings/details, and dashboard queries always filter by `organization.id`. Cross-organization ticket or user lookups return `404 Not Found`; unauthorized same-organization actions return `403 Forbidden`.
   - Passwords are validated on both client and server (`^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9]).{8,}$`) and hashed with `BCryptPasswordEncoder`.

---

## Database Schema and Migrations

Flyway runs automatically on startup (`spring.flyway.enabled: true`) while Hibernate runs in validation mode (`spring.jpa.hibernate.ddl-auto: validate`):

- **`V1__initial_schema.sql`**: Creates `users`, `tickets`, `comments`, and `ticket_history`.
- **`V2__admin_setup_state.sql` & `V3__organization_admin_setup.sql`**: Tracks legacy single-tenant setup state.
- **`V4__multi_tenant_organizations.sql`**:
  - Creates `organizations` (`id`, `name`, `registration_code`, `registration_code_active`, `active`, `created_at`, `updated_at`) with unique constraints on `name` and `registration_code`.
  - Seeds a default organization row from `admin_setup_state` (with a random `MIG-...` code) so existing data is preserved.
  - Adds `organization_id` to `users`, `tickets`, `comments`, and `ticket_history`, backfills existing records, and makes `organization_id` `NOT NULL`.
  - Adds tenant indexes and composite foreign keys (`uk_users_id_organization`, `uk_tickets_id_organization`) to enforce same-organization integrity at the MySQL level.

Keep existing MySQL databases intact; Flyway applies pending migrations automatically without dropping or resetting data.

---

## Frontend Routes

| Route | Access | Screen |
| --- | --- | --- |
| `/login` | Public | Sign-in form (`POST /api/auth/login`) with link to Create a New Organization |
| `/register-organization` | Public | Public organization registration + first Admin sign-up (`POST /api/auth/register-organization`); signs in the new Admin and redirects to the dashboard |
| `/register` | Public | Employee sign-up with organization registration code (`POST /api/auth/register`), redirects to `/login` on success |
| `/setup` | Operator (with key) | Private organization registration + initial admin setup (`POST /api/auth/setup-admin`), displays generated registration code |
| `/` | Authenticated | Role-specific dashboard (`Overview`), plus `OrganizationPanel` & Recharts charts for `ADMIN` |
| `/tickets` | Authenticated | Searchable, filterable ticket list (category, priority, status, and agent filter for `ADMIN`) |
| `/create` | `EMPLOYEE` | New support ticket form |
| `/tickets/:id` | Authorized user | Ticket description, inline edit/cancel (`EMPLOYEE` while `OPEN`), agent assignment (`ADMIN`), status selector (`AGENT`), comments, and activity timeline |
| `/users` | `ADMIN` | Organization member directory, search/role filter, create `AGENT`/`ADMIN` form, active/inactive toggle, and member details modal |
| `/profile` | Authenticated | View/edit name & email (`PUT /api/profile`) and change password (`PUT /api/profile/password`) |

---

## API Reference

All API routes are prefixed with `/api`. Interactive docs are available at `/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`).

### Authentication & Organization Setup

| Method & Path | Access | Purpose |
| --- | --- | --- |
| `POST /api/auth/register-organization` | Public (rate-limited) | Creates a new organization, its registration code, and its first `ADMIN`, returning JWT, user, and organization |
| `GET /api/auth/setup-status` | Public | Reports `{ "available": true\|false }` based on `ADMIN_SETUP_KEY` configuration; never exposes the key |
| `POST /api/auth/setup-admin` | Setup key | Creates an organization, its registration code, and its first `ADMIN`; returns JWT, user, and organization |
| `POST /api/auth/register` | Public | Registers an `EMPLOYEE` using an active organization registration code |
| `POST /api/auth/login` | Public | Authenticates an active user in an active organization and returns a JWT |
| `GET /api/auth/me` | Authenticated | Returns the authenticated user's `UserDto` |
| `POST /api/auth/logout` | Authenticated | Returns sign-out instructions for clearing the browser token |
| `PUT /api/profile` | Authenticated | Updates name and email after verifying current password; returns refreshed JWT |
| `PUT /api/profile/password` | Authenticated | Changes current user's password after verifying current password and confirmation |

### Organization & User Management (`ADMIN` Only)

| Method & Path | Access | Purpose |
| --- | --- | --- |
| `GET /api/organization` | `ADMIN` | Views current organization details, registration code, status, and employee/agent/ticket totals |
| `GET /api/organization/registration-code` | `ADMIN` | Views current organization's registration code and active flag |
| `POST /api/organization/registration-code/regenerate` | `ADMIN` | Generates a new registration code and activates it |
| `PATCH /api/organization/registration-code?active=true\|false` | `ADMIN` | Activates or deactivates the organization's registration code |
| `GET /api/users?search=&role=` | `ADMIN` | Lists/searches users in the admin's organization |
| `GET /api/users/{id}` | `ADMIN` | Views details for a user in the admin's organization |
| `POST /api/users` / `POST /api/users/agents` | `ADMIN` | Creates an `AGENT` in the admin's organization |
| `POST /api/users/admins` | `ADMIN` | Creates an additional `ADMIN` in the current Admin's organization; organizations can have multiple Admins |
| `PATCH /api/users/{id}/active?active=true\|false` | `ADMIN` | Activates or deactivates a same-organization account (cannot deactivate self) |

### Tickets, Comments & Dashboards

| Method & Path | Access | Purpose |
| --- | --- | --- |
| `POST /api/tickets` | `EMPLOYEE` | Creates a ticket in the employee's organization |
| `GET /api/tickets` | Authenticated | Lists role- and org-scoped tickets (`search`, `status`, `priority`, `category`, `assignedAgent`, `page`, `size`, `sort`) |
| `GET /api/tickets/{id}` | Authorized | Returns ticket details, comments, and activity history |
| `POST /api/tickets/{id}/comments` | Authorized | Adds a comment to an authorized ticket |
| `PUT /api/tickets/{id}` | `EMPLOYEE` | Edits own `OPEN` ticket |
| `DELETE /api/tickets/{id}` | `EMPLOYEE` | Cancels (`CLOSED`) own `OPEN` ticket |
| `PATCH /api/tickets/{id}/assignment?agentId=` | `ADMIN` | Assigns or unassigns an active same-organization `AGENT` |
| `PATCH /api/tickets/{id}/status?status=` | `AGENT` | Updates status of a ticket assigned to the agent |
| `GET /api/dashboard` | Authenticated | Returns org- and role-scoped summary counts and up to 8 recent tickets |
| `GET /api/dashboard/charts` | `ADMIN` | Returns status counts, priority counts, and per-agent workload for the admin's organization |
| `GET /api/agents/workload` | `ADMIN` | Returns active and resolved ticket counts per agent in the admin's organization |
| `GET /actuator/health` | Public | Validates database connectivity (`{"status":"UP"}`) |

---

## Environment Variables

Copy `.env.example` to `.env` in the project root before running locally. Never commit `.env` or share secrets.

| Variable | Purpose |
| --- | --- |
| `DB_URL` | JDBC URL (defaults to `jdbc:mysql://localhost:3306/workdesk?createDatabaseIfNotExist=true`) |
| `DB_USERNAME` | MySQL application username (defaults to `workdesk`) |
| `DB_PASSWORD` | MySQL application password |
| `JWT_SECRET` | HMAC signing secret (required, at least 32 characters) |
| `ADMIN_SETUP_KEY` | Optional private random key (32+ characters) used only by `/setup`; not required for public `/register-organization` |
| `APP_ORG_REGISTRATION_MAX_ATTEMPTS` | Optional max public org registrations per IP per window (defaults to `5`) |
| `APP_ORG_REGISTRATION_WINDOW_MINUTES` | Optional sliding rate-limit window in minutes for public org registration (defaults to `10`) |
| `CORS_ORIGIN` | Allowed frontend origin (defaults to `http://localhost:5173`) |
| `VITE_API_URL` | Backend API base URL compiled into the frontend at build time (e.g. `http://localhost:8080/api`) |
| `PORT` | Backend HTTP port (defaults to `8080`) |

---

## Run Locally

Requirements: Java 21, Maven 3.9+, Node.js 20+, npm 10+, and MySQL 8.

1. Create the database and application user in MySQL:
   ```sql
   CREATE DATABASE IF NOT EXISTS workdesk;
   CREATE USER IF NOT EXISTS 'workdesk'@'localhost' IDENTIFIED BY 'choose-the-same-value-as-DB_PASSWORD';
   ALTER USER 'workdesk'@'localhost' IDENTIFIED BY 'choose-the-same-value-as-DB_PASSWORD';
   GRANT ALL PRIVILEGES ON workdesk.* TO 'workdesk'@'localhost';
   FLUSH PRIVILEGES;
   ```
2. Copy `.env.example` to `.env` in the project root and set `DB_PASSWORD` and `JWT_SECRET`. Set `ADMIN_SETUP_KEY` only if you intend to use the optional operator-only `/setup` flow.
   - `application.yml` imports `.env` from either the project root (`./.env`) or `backend/` (`../.env`). If launching from an IDE, set the working directory to the project root or `backend/`, or supply the variables in your Run Configuration.
3. Start the backend:
   ```powershell
   cd backend
   mvn -s ../.mvn/settings.xml spring-boot:run
   ```
4. In a second terminal, start the frontend:
   ```powershell
   cd frontend
   npm.cmd install
   npm.cmd run dev
   ```
5. Useful local URLs:
   - Web UI: [http://localhost:5173](http://localhost:5173)
   - Public org registration: [http://localhost:5173/register-organization](http://localhost:5173/register-organization)
   - Operator org setup: [http://localhost:5173/setup](http://localhost:5173/setup)
   - Swagger UI: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
   - Health check: [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)

---

## Tests and Production Builds

```powershell
# Backend unit tests & JAR package
cd backend
mvn -s ../.mvn/settings.xml test
mvn -s ../.mvn/settings.xml package

# Frontend production build
cd ..\frontend
npm.cmd install
npm.cmd run build
```

*(Note: on standard PowerShell setups where `npm.ps1` script execution is restricted, use `npm.cmd`; on macOS/Linux/unrestricted shells, `npm` works directly. Omit `-s ../.mvn/settings.xml` if you use your global Maven repository instead of the workspace `.m2` cache.)*

Backend test coverage (the implementation report for the public organization registration changes recorded `34` JUnit 5 + Mockito/Spring Security unit tests):
- `AdminSetupControllerTest` (`6` tests): setup key validation, organization + admin creation, duplicate organization/email rejection, concurrent setup serialization, and unauthenticated admin creation denial.
- `OrganizationControllerTest` (`3` tests): admin code viewing/regeneration/activation and `@PreAuthorize` enforcement denying `EMPLOYEE` and `AGENT` access to organization, user, assignment, and chart endpoints.
- `PublicOrganizationRegistrationTest` (`7` tests): public org registration without `ADMIN_SETUP_KEY`, automatic `ADMIN` + JWT issuance and `JwtFilter` verification, duplicate email/org rejection, Bean Validation + password mismatch rejection, prevention of user-controlled `role`/`organizationId`, transaction rollback on admin save failure, and per-IP rate limiting.
- `WorkDeskControllerTest` (`18` tests): code-based employee registration, invalid/revoked code rejection, duplicate email non-leakage, DTO role/org field isolation, employee/agent/admin cross-tenant and intra-tenant ticket/comment/user boundaries, org-scoped dashboard/chart queries, and authenticated password changes.

The frontend currently has no automated test suite and is verified via `vite build`.

---

## Deployment

1. **Database**: Provision a managed MySQL 8 or TiDB Cloud instance and restrict inbound access to the API host.
2. **Backend (Render)**: Deploy `backend/` using [backend/Dockerfile](backend/Dockerfile) with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `PORT`, `CORS_ORIGIN`, and (optionally) `ADMIN_SETUP_KEY`. Flyway applies migrations on startup.
3. **Frontend (Vercel)**: Deploy `frontend/` (root directory `frontend`; SPA rewrites are defined in `frontend/vercel.json`) with `VITE_API_URL=https://<api-host>/api`.
4. **CORS & Verification**: Set `CORS_ORIGIN` on the backend to your exact HTTPS frontend origin, restart/redeploy the API, then verify `/actuator/health`, `/swagger-ui.html`, `/register-organization`, `/register`, `/login`, and ticket workflows.

---


