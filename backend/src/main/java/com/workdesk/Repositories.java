package com.workdesk;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.*;

interface OrganizationRepository extends JpaRepository<Organization, Long> {
    Optional<Organization> findByRegistrationCodeAndActiveTrueAndRegistrationCodeActiveTrue(String registrationCode);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByRegistrationCode(String registrationCode);
}

interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    List<User> findAllByOrganization_Id(Long organizationId);

    Optional<User> findByIdAndOrganization_Id(Long id, Long organizationId);

    Optional<User> findByIdAndOrganization_IdAndRoleAndActiveTrue(Long id, Long organizationId, Role role);

    long countByRole(Role role);

    long countByOrganization_Id(Long organizationId);

    long countByOrganization_IdAndRole(Long organizationId, Role role);
}

interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {
    @Override
    @EntityGraph(attributePaths = {"creator", "agent"})
    List<Ticket> findAll(Specification<Ticket> specification);

    @Override
    @EntityGraph(attributePaths = {"creator", "agent"})
    Page<Ticket> findAll(Specification<Ticket> specification, Pageable pageable);

    @EntityGraph(attributePaths = {"creator", "agent"})
    Optional<Ticket> findByIdAndOrganization_Id(Long id, Long organizationId);

    @EntityGraph(attributePaths = {"creator", "agent"})
    List<Ticket> findByOrganization_Id(Long organizationId);

    @EntityGraph(attributePaths = {"creator", "agent"})
    List<Ticket> findByOrganization_IdAndCreator_Id(Long organizationId, Long creatorId);

    @EntityGraph(attributePaths = {"creator", "agent"})
    List<Ticket> findByOrganization_IdAndAgent_Id(Long organizationId, Long agentId);

    @Query("select t from Ticket t join fetch t.creator left join fetch t.agent where t.organization.id = :organizationId")
    List<Ticket> findAllDetailedByOrganizationId(@Param("organizationId") Long organizationId);

    @Query("select t from Ticket t join fetch t.creator left join fetch t.agent where t.id = :id and t.organization.id = :organizationId")
    Optional<Ticket> findDetailedByIdAndOrganizationId(@Param("id") Long id, @Param("organizationId") Long organizationId);

    long countByOrganization_Id(Long organizationId);
}

interface CommentRepository extends JpaRepository<TicketComment, Long> {
    @EntityGraph(attributePaths = "author")
    List<TicketComment> findByTicket_IdAndOrganization_IdOrderByCreatedAtAsc(Long ticketId, Long organizationId);
}

interface HistoryRepository extends JpaRepository<TicketHistory, Long> {
    @EntityGraph(attributePaths = "actor")
    List<TicketHistory> findByTicket_IdAndOrganization_IdOrderByCreatedAtAsc(Long ticketId, Long organizationId);
}
