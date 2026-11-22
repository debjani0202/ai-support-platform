
package com.supportai.ticket.service;

import com.supportai.ai.TicketCategoryClassifier;

import com.supportai.audit.service.TicketAuditLogService;
import com.supportai.exception.ForbiddenException;
import com.supportai.exception.ResourceNotFoundException;
import com.supportai.notification.service.NotificationService;
import com.supportai.ticket.dto.CreateTicketRequest;
import com.supportai.ticket.dto.PageResponse;
import com.supportai.ticket.dto.TicketResponse;
import com.supportai.ticket.dto.TicketStatsResponse;
import com.supportai.ticket.dto.UpdateTicketRequest;
import com.supportai.ticket.entity.Ticket;
import com.supportai.ticket.entity.TicketPriority;
import com.supportai.ticket.entity.TicketCategory;
import com.supportai.ticket.repository.TicketRepository;
import com.supportai.ticket.repository.TicketSpecifications;
import com.supportai.user.entity.Role;
import com.supportai.user.entity.User;
import com.supportai.user.repository.UserRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;

/**
 * Contains the business rules that determine what an authenticated user
 * can do with a ticket.
 *
 * Ticket changes and their audit events participate in the same transaction.
 */
@Service
@Transactional
public class TicketService {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final TicketAuditLogService auditLogService;
    private final NotificationService notificationService;
    private final TicketCategoryClassifier categoryClassifier;
    private final TransactionOperations transactionOperations;

    /**
     * Constructor for backward compatibility and testing without a custom transaction manager.
     */
    public TicketService(
            TicketRepository ticketRepository,
            UserRepository userRepository,
            TicketAuditLogService auditLogService,
            NotificationService notificationService,
            TicketCategoryClassifier categoryClassifier
    ) {
        this(
                ticketRepository,
                userRepository,
                auditLogService,
                notificationService,
                categoryClassifier,
                TransactionOperations.withoutTransaction()
        );
    }

    /**
     * Primary constructor with transaction operations injection.
     */
    @Autowired
    public TicketService(
            TicketRepository ticketRepository,
            UserRepository userRepository,
            TicketAuditLogService auditLogService,
            NotificationService notificationService,
            TicketCategoryClassifier categoryClassifier,
            TransactionOperations transactionOperations
    ) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.categoryClassifier = categoryClassifier;
        this.transactionOperations = transactionOperations != null
                ? transactionOperations
                : TransactionOperations.withoutTransaction();
    }

    /**
     * Creates a ticket and records a CREATED audit event.
     *
     * Classification is executed outside the database transaction so that external
     * Ollama HTTP calls do not hold a database connection open. The subsequent database
     * operations participate in an atomic transaction managed by TransactionOperations.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TicketResponse createTicket(
            CreateTicketRequest request,
            Long currentUserId
    ) {
        TicketCategory category = request.category();

        if (category == null) {
            category = categoryClassifier.classify(
                    request.title(),
                    request.description()
            );
        }

        final TicketCategory resolvedCategory = category;

        return transactionOperations.execute(status -> {
            User currentUser = findUserById(currentUserId);

            Ticket ticket = new Ticket();
            ticket.setTitle(request.title());
            ticket.setDescription(request.description());
            ticket.setCategory(resolvedCategory);
            ticket.setPriority(request.priority());
            ticket.setCreatedBy(currentUser);

            Ticket savedTicket = ticketRepository.save(ticket);

            // Record who created the ticket and what was created.
            auditLogService.recordAction(
                    savedTicket,
                    currentUser,
                    "CREATED",
                    null,
                    "Ticket created: " + savedTicket.getTitle()
            );

            return mapToResponse(savedTicket);
        });
    }

    /**
     * Retrieves a paginated and filtered ticket list.
     *
     * Customers see their own tickets, agents see their assigned tickets,
     * and administrators can see all tickets.
     */
    @Transactional(readOnly = true)
    public PageResponse<TicketResponse> getTickets(
            int page,
            int size,
            String sortBy,
            String direction,
            String status,
            String search,
            TicketPriority priority,
            TicketCategory category,
            Long assignedAgentId,
            Long currentUserId,
            Role currentUserRole
    ) {
        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page number cannot be negative"
            );
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100"
            );
        }

        if (!"asc".equalsIgnoreCase(direction)
                && !"desc".equalsIgnoreCase(direction)) {
            throw new IllegalArgumentException(
                    "Direction must be asc or desc"
            );
        }

        // Allow only known entity fields for sorting.
        if (sortBy == null || !Set.of(
                "id",
                "title",
                "status",
                "priority",
                "category",
                "createdAt",
                "updatedAt"
        ).contains(sortBy)) {
            throw new IllegalArgumentException(
                    "Invalid sort field"
            );
        }

        // Only administrators may select another agent's tickets.
        if (assignedAgentId != null
                && currentUserRole != Role.ADMIN) {
            throw new ForbiddenException(
                    "Only administrators can filter by assigned agent"
            );
        }

        if (assignedAgentId != null && assignedAgentId < 1) {
            throw new IllegalArgumentException(
                    "Assigned agent ID must be positive"
            );
        }

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Direction.fromString(direction),
                        sortBy
                )
        );

        // Build filters dynamically so any combination can be used.
        Specification<Ticket> specification =
                TicketSpecifications.notDeleted()
                        .and(TicketSpecifications.hasStatus(status))
                        .and(TicketSpecifications.hasPriority(priority))
                        .and(TicketSpecifications.hasCategory(category))
                        .and(TicketSpecifications.matchesSearch(search));

        // Enforce visibility in the database query itself.
        if (currentUserRole == Role.CUSTOMER) {
            specification = specification.and(
                    TicketSpecifications.createdBy(currentUserId)
            );
        } else if (currentUserRole == Role.AGENT) {
            specification = specification.and(
                    TicketSpecifications.assignedTo(currentUserId)
            );
        } else if (currentUserRole == Role.ADMIN) {
            specification = specification.and(
                    TicketSpecifications.assignedToIfProvided(
                            assignedAgentId
                    )
            );
        } else {
            throw new ForbiddenException(
                    "You are not allowed to access tickets"
            );
        }

        Page<Ticket> ticketPage =
                ticketRepository.findAll(specification, pageable);

        return new PageResponse<>(
                ticketPage.getContent()
                        .stream()
                        .map(this::mapToResponse)
                        .toList(),
                ticketPage.getNumber(),
                ticketPage.getSize(),
                ticketPage.getTotalElements(),
                ticketPage.getTotalPages(),
                ticketPage.isFirst(),
                ticketPage.isLast()
        );
    }

    /**
     * Retrieves aggregate ticket statistics scoped to the user's role:
     * - CUSTOMER sees counts of tickets they created.
     * - AGENT sees counts of tickets assigned to them.
     * - ADMIN sees platform-wide counts across all tickets.
     */
    @Transactional(readOnly = true)
    public TicketStatsResponse getTicketStats(
            Long currentUserId,
            Role currentUserRole
    ) {
        if (currentUserRole == Role.CUSTOMER) {
            return ticketRepository.getTicketStatsForCustomer(currentUserId);
        } else if (currentUserRole == Role.AGENT) {
            return ticketRepository.getTicketStatsForAgent(currentUserId);
        } else if (currentUserRole == Role.ADMIN) {
            return ticketRepository.getTicketStatsForAdmin();
        } else {
            throw new ForbiddenException(
                    "You are not allowed to access ticket statistics"
            );
        }
    }

    /**
     * Retrieves a ticket after checking the user's access permissions.
     */
    @Transactional(readOnly = true)
    public TicketResponse getTicketById(
            Long ticketId,
            Long currentUserId,
            Role currentUserRole
    ) {
        Ticket ticket = findActiveTicketById(ticketId);

        validateTicketAccess(
                ticket,
                currentUserId,
                currentUserRole
        );

        return mapToResponse(ticket);
    }

    /**
     * Updates ticket information and records actual status changes.
     */
    public TicketResponse updateTicket(
            Long ticketId,
            UpdateTicketRequest request,
            Long currentUserId,
            Role currentUserRole
    ) {
        Ticket ticket = findActiveTicketById(ticketId);

        validateTicketAccess(
                ticket,
                currentUserId,
                currentUserRole
        );

        // Save the original values before changing the ticket.

        String oldStatus = ticket.getStatus();
        String oldTitle = ticket.getTitle();
        String oldDescription = ticket.getDescription();
        TicketCategory oldCategory = ticket.getCategory();
        TicketPriority oldPriority = ticket.getPriority();

        // Pre-mutation validation for CUSTOMER
        if (currentUserRole == Role.CUSTOMER) {
            // Prohibit editing CLOSED tickets (OPEN, IN_PROGRESS, RESOLVED are permitted)
            if ("CLOSED".equalsIgnoreCase(oldStatus)) {
                throw new ForbiddenException("Customers cannot edit closed tickets");
            }

            // Prohibit status alteration
            if (!Objects.equals(oldStatus, request.status())) {
                throw new ForbiddenException("Customers cannot change ticket status");
            }

            // Prohibit category alteration in either direction (including null <-> non-null)
            if (!Objects.equals(oldCategory, request.category())) {
                throw new ForbiddenException("Customers cannot change ticket category");
            }

            // Prohibit priority alteration
            if (!Objects.equals(oldPriority, request.priority())) {
                throw new ForbiddenException("Customers cannot change ticket priority");
            }

            // Customers may change only title and description
            ticket.setTitle(request.title());
            ticket.setDescription(request.description());
        }

        // Permitted AGENT and ADMIN behavior preserved intact
        if (currentUserRole == Role.AGENT
                || currentUserRole == Role.ADMIN) {
            ticket.setTitle(request.title());
            ticket.setDescription(request.description());
            if (request.category() != null) {
                ticket.setCategory(request.category());
            }

            ticket.setPriority(request.priority());

            validateStatusTransition(oldStatus, request.status());
            ticket.setStatus(request.status());
        }

        Ticket updatedTicket = ticketRepository.save(ticket);

        boolean titleChanged = !Objects.equals(oldTitle, updatedTicket.getTitle());
        boolean descriptionChanged = !Objects.equals(oldDescription, updatedTicket.getDescription());
        boolean categoryChanged = !Objects.equals(oldCategory, updatedTicket.getCategory());
        boolean priorityChanged = !Objects.equals(oldPriority, updatedTicket.getPriority());
        boolean statusChanged = !Objects.equals(oldStatus, updatedTicket.getStatus());

        if (titleChanged || descriptionChanged || categoryChanged || priorityChanged || statusChanged) {
            User actor = findUserById(currentUserId);

            if (titleChanged) {
                auditLogService.recordAction(
                        updatedTicket,
                        actor,
                        "TITLE_CHANGED",
                        oldTitle,
                        updatedTicket.getTitle()
                );
            }

            if (descriptionChanged) {
                auditLogService.recordAction(
                        updatedTicket,
                        actor,
                        "DESCRIPTION_CHANGED",
                        oldDescription,
                        updatedTicket.getDescription()
                );
            }

            if (categoryChanged) {
                auditLogService.recordAction(
                        updatedTicket,
                        actor,
                        "CATEGORY_CHANGED",
                        oldCategory != null ? oldCategory.name() : null,
                        updatedTicket.getCategory() != null ? updatedTicket.getCategory().name() : null
                );
            }

            if (priorityChanged) {
                auditLogService.recordAction(
                        updatedTicket,
                        actor,
                        "PRIORITY_CHANGED",
                        oldPriority != null ? oldPriority.name() : null,
                        updatedTicket.getPriority() != null ? updatedTicket.getPriority().name() : null
                );
            }

            if (statusChanged) {
                auditLogService.recordAction(
                        updatedTicket,
                        actor,
                        "STATUS_CHANGED",
                        oldStatus,
                        updatedTicket.getStatus()
                );

                Long creatorId = updatedTicket.getCreatedBy().getId();

                User assignedAgent = updatedTicket.getAssignedTo();
                Long assignedAgentId = assignedAgent != null
                        ? assignedAgent.getId()
                        : null;

                String notificationMessage =
                        "Ticket #" + updatedTicket.getId()
                                + " status changed from "
                                + oldStatus + " to "
                                + updatedTicket.getStatus()
                                + ": " + updatedTicket.getTitle();

                // Notify the creator unless they made the change.
                if (!Objects.equals(creatorId, currentUserId)) {
                    notificationService.createNotification(
                            updatedTicket.getCreatedBy(),
                            updatedTicket,
                            "TICKET_UPDATED",
                            notificationMessage
                    );
                }

                // Notify the assigned agent without duplicates.
                if (assignedAgent != null
                        && !Objects.equals(assignedAgentId, currentUserId)
                        && !Objects.equals(assignedAgentId, creatorId)) {
                    notificationService.createNotification(
                            assignedAgent,
                            updatedTicket,
                            "TICKET_UPDATED",
                            notificationMessage
                    );
                }
            }
        }

        return mapToResponse(updatedTicket);
    }

    /**
     * Assigns a ticket to an agent.
     * Only administrators can perform this operation.
     */
    public TicketResponse assignTicket(
            Long ticketId,
            Long agentId,
            Long currentUserId,
            Role currentUserRole
    ) {
        if (currentUserRole != Role.ADMIN) {
            throw new ForbiddenException(
                    "Only administrators can assign tickets"
            );
        }

        Ticket ticket = findActiveTicketById(ticketId);
        User agent = findUserById(agentId);

        if (agent.getRole() != Role.AGENT) {
            throw new IllegalArgumentException(
                    "The selected user is not an agent"
            );
        }

        // Remember the previous assignee before updating the ticket.
        Long oldAgentId = ticket.getAssignedTo() != null
                ? ticket.getAssignedTo().getId()
                : null;

        ticket.setAssignedTo(agent);

        Ticket updatedTicket = ticketRepository.save(ticket);

        // Avoid creating duplicate events when the assignee is unchanged.
        if (!Objects.equals(oldAgentId, agent.getId())) {
            User actor = findUserById(currentUserId);

            auditLogService.recordAction(
                    updatedTicket,
                    actor,
                    "ASSIGNED",
                    oldAgentId != null ? oldAgentId.toString() : null,
                    agent.getId().toString()
            );

            notificationService.createNotification(
                    agent,
                    updatedTicket,
                    "TICKET_ASSIGNED",
                    "Ticket #" + updatedTicket.getId()
                            + " has been assigned to you: "
                            + updatedTicket.getTitle()
            );
        }

        return mapToResponse(updatedTicket);
    }

    /**
     * Deletes a ticket only when the existing access rules permit it.
     */
    public void deleteTicket(
            Long ticketId,
            Long currentUserId,
            Role currentUserRole
    ) {
        Ticket ticket = findActiveTicketById(ticketId);

        validateTicketAccess(
                ticket,
                currentUserId,
                currentUserRole
        );

        // Customers cannot delete tickets.
        if (currentUserRole == Role.CUSTOMER) {
            throw new ForbiddenException(
                    "Customers cannot delete tickets"
            );
        }

        User actor = findUserById(currentUserId);
        LocalDateTime deletionTime = LocalDateTime.now();

        auditLogService.recordAction(
                ticket,
                actor,
                "DELETED",
                ticket.getStatus(),
                "DELETED",
                deletionTime
        );

        ticket.setDeletedAt(deletionTime);
        ticketRepository.save(ticket);
    }

    /**
     * Finds an active, non-deleted ticket or throws a not-found exception.
     */
    private Ticket findActiveTicketById(Long ticketId) {
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Ticket not found with ID: " + ticketId
                        )
                );

        if (ticket.getDeletedAt() != null) {
            throw new ResourceNotFoundException(
                    "Ticket not found with ID: " + ticketId
            );
        }

        return ticket;
    }

    /**
     * Finds a user or throws a not-found exception.
     */
    private User findUserById(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User not found with ID: " + userId
                        )
                );
    }

    /**
     * Enforces the existing role-based ticket access rules.
     */
    private void validateTicketAccess(
            Ticket ticket,
            Long currentUserId,
            Role currentUserRole
    ) {
        if (currentUserRole == Role.ADMIN) {
            return;
        }

        if (currentUserRole == Role.CUSTOMER) {
            if (ticket.getCreatedBy() == null
                    || !ticket.getCreatedBy().getId()
                            .equals(currentUserId)) {
                throw new ForbiddenException(
                        "You are not allowed to access this ticket"
                );
            }

            return;
        }

        if (currentUserRole == Role.AGENT) {
            if (ticket.getAssignedTo() == null
                    || !ticket.getAssignedTo().getId()
                            .equals(currentUserId)) {
                throw new ForbiddenException(
                        "You are not allowed to access this ticket"
                );
            }

            return;
        }

        throw new ForbiddenException(
                "You are not allowed to access this ticket"
        );
    }

    /**
     * Converts the Ticket entity into the API response DTO.
     */
    private TicketResponse mapToResponse(Ticket ticket) {
        return new TicketResponse(
                ticket.getId(),
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getStatus(),
                ticket.getCategory(),
                ticket.getPriority(),
                ticket.getCreatedBy().getId(),
                ticket.getAssignedTo() != null
                        ? ticket.getAssignedTo().getId()
                        : null,
                ticket.getCreatedAt(),
                ticket.getUpdatedAt()
        );
    }


private void validateStatusTransition(String currentStatus, String nextStatus) {
    if (Objects.equals(currentStatus, nextStatus)) {
        return;
    }

    boolean allowed = switch (currentStatus) {
        case "OPEN" -> "IN_PROGRESS".equals(nextStatus);
        case "IN_PROGRESS" -> "RESOLVED".equals(nextStatus);
        case "RESOLVED" -> "CLOSED".equals(nextStatus);
        case "CLOSED" -> false;
        default -> false;
    };

    if (!allowed) {
        throw new IllegalArgumentException(
                "Invalid ticket status transition: "
                        + currentStatus + " -> " + nextStatus
        );
    }
}


}
