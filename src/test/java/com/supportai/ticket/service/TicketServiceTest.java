
package com.supportai.ticket.service;

import com.supportai.ai.HybridTicketCategoryClassifier;
import com.supportai.ai.OllamaTicketCategoryClassifier;
import com.supportai.ai.RuleBasedTicketCategoryClassifier;
import com.supportai.ai.TicketCategoryClassifier;

import com.supportai.ticket.dto.PageResponse;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.time.LocalDateTime;

import com.supportai.audit.service.TicketAuditLogService;
import com.supportai.notification.service.NotificationService;
import com.supportai.exception.ForbiddenException;
import com.supportai.exception.ResourceNotFoundException;
import com.supportai.ticket.dto.CreateTicketRequest;
import com.supportai.ticket.dto.TicketResponse;
import com.supportai.ticket.dto.TicketStatsResponse;
import com.supportai.ticket.dto.UpdateTicketRequest;
import com.supportai.ticket.entity.Ticket;
import com.supportai.ticket.entity.TicketCategory;
import com.supportai.ticket.entity.TicketPriority;
import com.supportai.ticket.repository.TicketRepository;
import com.supportai.user.entity.Role;
import com.supportai.user.entity.User;
import com.supportai.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.support.TransactionOperations;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class TicketServiceTest {

    private TicketRepository ticketRepository;
    private UserRepository userRepository;
    private TicketAuditLogService auditLogService;
    private NotificationService notificationService;
    private TicketCategoryClassifier categoryClassifier;
    private TicketService ticketService;

    @BeforeEach
    void setUp() {
        ticketRepository = mock(TicketRepository.class);
        userRepository = mock(UserRepository.class);
        auditLogService = mock(TicketAuditLogService.class);
        notificationService = mock(NotificationService.class);
        categoryClassifier = mock(TicketCategoryClassifier.class);

        ticketService = new TicketService(
                ticketRepository,
                userRepository,
                auditLogService,
                notificationService,
                categoryClassifier);
    }

    @Test
    void createTicketShouldSaveTicketAndRecordAuditEvent() {
        // Arrange
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        when(userRepository.findById(customerId))
                .thenReturn(Optional.of(customer));

        CreateTicketRequest request = new CreateTicketRequest(
                "Cannot log in",
                "I cannot access my account.",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.HIGH
        );

        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        TicketResponse response =
                ticketService.createTicket(request, customerId);

        // Assert
        verify(userRepository).findById(customerId);
        verify(ticketRepository).save(any(Ticket.class));

        assertEquals("Cannot log in", response.title());
        assertEquals(
                "I cannot access my account.",
                response.description()
        );
        assertEquals("OPEN", response.status());
        assertEquals(
                TicketCategory.ACCOUNT_ACCESS,
                response.category()
        );
        assertEquals(TicketPriority.HIGH, response.priority());
        assertEquals(customerId, response.createdBy());
        assertNull(response.assignedTo());

        verify(auditLogService).recordAction(
                any(Ticket.class),
                eq(customer),
                eq("CREATED"),
                isNull(),
                eq("Ticket created: Cannot log in")
        );
    }

    @Test
    void createTicketShouldClassifyCategoryWhenCategoryIsMissing() {
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);
        when(userRepository.findById(customerId))
                .thenReturn(Optional.of(customer));

        when(categoryClassifier.classify(
                anyString(), anyString()))
                .thenReturn(TicketCategory.ACCOUNT_ACCESS);

        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CreateTicketRequest request = new CreateTicketRequest(
                "Cannot log in",
                "I cannot access my account.",
                null,
                TicketPriority.HIGH
        );

        TicketResponse response =
                ticketService.createTicket(request, customerId);

        assertEquals(TicketCategory.ACCOUNT_ACCESS, response.category());

        verify(categoryClassifier).classify(
                "Cannot log in",
                "I cannot access my account."
        );
        verify(ticketRepository).save(any(Ticket.class));
    }

    @Test
    void createTicketShouldNotClassifyCategoryWhenCategoryIsProvided() {
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);
        when(userRepository.findById(customerId))
                .thenReturn(Optional.of(customer));

        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CreateTicketRequest request = new CreateTicketRequest(
                "Cannot log in",
                "I cannot access my account.",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.HIGH
        );

        TicketResponse response =
                ticketService.createTicket(request, customerId);

        assertEquals(TicketCategory.ACCOUNT_ACCESS, response.category());
        verifyNoInteractions(categoryClassifier);
    }

    @Test
    void createTicketShouldCreateTicketWithNullCategoryWhenClassificationReturnsNull() {
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);
        when(userRepository.findById(customerId))
                .thenReturn(Optional.of(customer));

        when(categoryClassifier.classify(
                anyString(), anyString()))
                .thenReturn(null);

        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CreateTicketRequest request = new CreateTicketRequest(
                "Custom query",
                "Some unique question not matching rules.",
                null,
                TicketPriority.LOW
        );

        TicketResponse response =
                ticketService.createTicket(request, customerId);

        assertNull(response.category());

        verify(categoryClassifier).classify(
                "Custom query",
                "Some unique question not matching rules."
        );
        verify(ticketRepository).save(any(Ticket.class));
        verify(auditLogService).recordAction(
                any(Ticket.class),
                eq(customer),
                eq("CREATED"),
                isNull(),
                eq("Ticket created: Custom query")
        );
    }

    @Test
    void createTicketShouldPersistTicketAndRecordAuditWhenHybridClassifierEncountersOllamaFailure() {
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RuleBasedTicketCategoryClassifier realRuleBased = new RuleBasedTicketCategoryClassifier();
        OllamaTicketCategoryClassifier mockOllama = mock(OllamaTicketCategoryClassifier.class);
        when(mockOllama.classify(anyString(), anyString()))
                .thenThrow(new RuntimeException("Simulated Ollama connection timeout / failure"));

        HybridTicketCategoryClassifier realHybridClassifier =
                new HybridTicketCategoryClassifier(realRuleBased, mockOllama);

        TicketService serviceWithRealHybrid = new TicketService(
                ticketRepository,
                userRepository,
                auditLogService,
                notificationService,
                realHybridClassifier
        );

        CreateTicketRequest request = new CreateTicketRequest(
                "Unusual inquiry",
                "This text does not match any rule in RuleBasedTicketCategoryClassifier.",
                null,
                TicketPriority.MEDIUM
        );

        TicketResponse response = serviceWithRealHybrid.createTicket(request, customerId);

        // Verification 1: Ticket was created with null category due to AI failure fallback
        assertNull(response.category(), "Category should be null when rule doesn't match and Ollama throws");
        assertEquals("Unusual inquiry", response.title());
        assertEquals("OPEN", response.status());

        // Verification 2: Ticket was saved in repository
        verify(ticketRepository).save(any(Ticket.class));

        // Verification 3: Audit log "CREATED" event was recorded
        verify(auditLogService).recordAction(
                any(Ticket.class),
                eq(customer),
                eq("CREATED"),
                isNull(),
                eq("Ticket created: Unusual inquiry")
        );
    }

    @Test
    void createTicketShouldPersistTicketAndRecordAuditWhenAiProviderIsDisabledInProduction() {
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RuleBasedTicketCategoryClassifier realRuleBased = new RuleBasedTicketCategoryClassifier();
        // In production (app.ai.provider=none), ollamaClassifier bean is null
        HybridTicketCategoryClassifier prodHybridClassifier =
                new HybridTicketCategoryClassifier(realRuleBased, null);

        TicketService serviceInProd = new TicketService(
                ticketRepository,
                userRepository,
                auditLogService,
                notificationService,
                prodHybridClassifier
        );

        // Case A: Missing category with rule match -> classifies via rule
        CreateTicketRequest matchRequest = new CreateTicketRequest(
                "Cannot log in",
                "My account is locked out.",
                null,
                TicketPriority.HIGH
        );
        TicketResponse matchResponse = serviceInProd.createTicket(matchRequest, customerId);
        assertEquals(TicketCategory.ACCOUNT_ACCESS, matchResponse.category());

        // Case B: Missing category with no rule match -> falls back to null category safely
        CreateTicketRequest unmatchRequest = new CreateTicketRequest(
                "Random query",
                "Unmatched text.",
                null,
                TicketPriority.LOW
        );
        TicketResponse unmatchResponse = serviceInProd.createTicket(unmatchRequest, customerId);
        assertNull(unmatchResponse.category());
        verify(ticketRepository, atLeast(2)).save(any(Ticket.class));
        verify(auditLogService).recordAction(
                any(Ticket.class),
                eq(customer),
                eq("CREATED"),
                isNull(),
                eq("Ticket created: Random query")
        );
    }

    @Test
    void createTicketShouldExecuteClassificationBeforeTransactionOperations() {
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(categoryClassifier.classify(anyString(), anyString())).thenReturn(TicketCategory.GENERAL_QUERY);

        TransactionOperations mockTxOps = mock(TransactionOperations.class);
        when(mockTxOps.execute(any())).thenAnswer(invocation -> {
            org.springframework.transaction.support.TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(org.springframework.transaction.TransactionStatus.class));
        });

        TicketService serviceWithMockTx = new TicketService(
                ticketRepository,
                userRepository,
                auditLogService,
                notificationService,
                categoryClassifier,
                mockTxOps
        );

        CreateTicketRequest request = new CreateTicketRequest(
                "General question",
                "Need help.",
                null,
                TicketPriority.MEDIUM
        );

        TicketResponse response = serviceWithMockTx.createTicket(request, customerId);

        assertEquals(TicketCategory.GENERAL_QUERY, response.category());

        InOrder inOrder = inOrder(categoryClassifier, mockTxOps);
        inOrder.verify(categoryClassifier).classify("General question", "Need help.");
        inOrder.verify(mockTxOps).execute(any());
    }

    @Test
    void createTicketShouldFailWhenCustomerDoesNotExist() {
        // Arrange
        Long customerId = 999L;

        when(userRepository.findById(customerId))
                .thenReturn(Optional.empty());

        CreateTicketRequest request = new CreateTicketRequest(
                "Cannot log in",
                "I cannot access my account.",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.HIGH
        );

        // Act and Assert
        assertThrows(
                ResourceNotFoundException.class,
                () -> ticketService.createTicket(request, customerId)
        );

        verify(userRepository).findById(customerId);
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void customerShouldNotAccessAnotherCustomersTicket() {
        // Arrange
        Long ticketId = 100L;
        Long ownerId = 10L;
        Long anotherCustomerId = 20L;

        User owner = mock(User.class);
        when(owner.getId()).thenReturn(ownerId);

        Ticket ticket = new Ticket(
                "Private ticket",
                "Customer-specific details",
                "OPEN"
        );
        ticket.setCreatedBy(owner);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));

        // Act and Assert
        assertThrows(
                ForbiddenException.class,
                () -> ticketService.getTicketById(
                        ticketId,
                        anotherCustomerId,
                        Role.CUSTOMER
                )
        );

        verify(ticketRepository).findById(ticketId);
    }

    @Test
    void nonAdminShouldNotAssignTicket() {
        // Arrange
        Long ticketId = 100L;
        Long agentId = 30L;
        Long customerId = 10L;

        // Act and Assert
        assertThrows(
                ForbiddenException.class,
                () -> ticketService.assignTicket(
                        ticketId,
                        agentId,
                        customerId,
                        Role.CUSTOMER
                )
        );

        // Permission must be checked before database access.
        verifyNoInteractions(ticketRepository);
        verifyNoInteractions(userRepository);
        verifyNoInteractions(auditLogService);
    }

    @Test
    void customerShouldNotDeleteTicket() {
        // Arrange
        Long ticketId = 100L;
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket(
                "My ticket",
                "Ticket details",
                "OPEN"
        );
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));

        // Act and Assert
        assertThrows(
                ForbiddenException.class,
                () -> ticketService.deleteTicket(
                        ticketId,
                        customerId,
                        Role.CUSTOMER
                )
        );

        verify(ticketRepository).findById(ticketId);
        verify(ticketRepository, never()).delete(any(Ticket.class));
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void customerShouldNotDeleteAnotherCustomerTicket() {
        Long ticketId = 100L;
        Long ownerId = 10L;
        Long anotherCustomerId = 20L;

        User owner = mock(User.class);
        when(owner.getId()).thenReturn(ownerId);

        Ticket ticket = new Ticket("Title", "Desc", "OPEN");
        ticket.setCreatedBy(owner);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        assertThrows(
                ForbiddenException.class,
                () -> ticketService.deleteTicket(ticketId, anotherCustomerId, Role.CUSTOMER)
        );

        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void adminShouldSoftDeleteTicketAndRecordAuditEvent() {
        Long ticketId = 100L;
        Long adminId = 1L;
        Long customerId = 10L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Delete me", "Ticket to be soft-deleted", "OPEN");
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ticketService.deleteTicket(ticketId, adminId, Role.ADMIN);

        assertNotNull(ticket.getDeletedAt());
        assertTrue(ticket.isDeleted());

        verify(ticketRepository).save(ticket);
        verify(ticketRepository, never()).delete(any(Ticket.class));
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(admin),
                eq("DELETED"),
                eq("OPEN"),
                eq("DELETED"),
                eq(ticket.getDeletedAt())
        );
    }

    @Test
    void agentShouldSoftDeleteAssignedTicketAndRecordAuditEvent() {
        Long ticketId = 100L;
        Long agentId = 30L;

        User agent = mock(User.class);
        when(agent.getId()).thenReturn(agentId);

        Ticket ticket = new Ticket("Agent ticket", "Assigned ticket", "IN_PROGRESS");
        ticket.setAssignedTo(agent);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(agentId)).thenReturn(Optional.of(agent));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ticketService.deleteTicket(ticketId, agentId, Role.AGENT);

        assertNotNull(ticket.getDeletedAt());
        assertTrue(ticket.isDeleted());

        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(agent),
                eq("DELETED"),
                eq("IN_PROGRESS"),
                eq("DELETED"),
                eq(ticket.getDeletedAt())
        );
    }

    @Test
    void agentShouldNotDeleteUnassignedTicket() {
        Long ticketId = 100L;
        Long assignedAgentId = 30L;
        Long requestingAgentId = 40L;

        User assignedAgent = mock(User.class);
        when(assignedAgent.getId()).thenReturn(assignedAgentId);

        Ticket ticket = new Ticket("Title", "Desc", "OPEN");
        ticket.setAssignedTo(assignedAgent);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        assertThrows(
                ForbiddenException.class,
                () -> ticketService.deleteTicket(ticketId, requestingAgentId, Role.AGENT)
        );

        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void deleteTicketShouldFailWhenTicketAlreadySoftDeleted() {
        Long ticketId = 100L;
        Long adminId = 1L;

        Ticket ticket = new Ticket("Already deleted", "Desc", "OPEN");
        ticket.setDeletedAt(LocalDateTime.now().minusHours(1));

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        assertThrows(
                ResourceNotFoundException.class,
                () -> ticketService.deleteTicket(ticketId, adminId, Role.ADMIN)
        );

        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void deleteTicketShouldFailWhenTicketDoesNotExist() {
        Long ticketId = 999L;
        Long adminId = 1L;

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> ticketService.deleteTicket(ticketId, adminId, Role.ADMIN)
        );

        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void getTicketByIdShouldFailWhenTicketIsSoftDeleted() {
        Long ticketId = 100L;
        Long adminId = 1L;

        Ticket ticket = new Ticket("Deleted", "Desc", "OPEN");
        ticket.setDeletedAt(LocalDateTime.now().minusHours(2));

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        assertThrows(
                ResourceNotFoundException.class,
                () -> ticketService.getTicketById(ticketId, adminId, Role.ADMIN)
        );
    }

    @Test
    void updateTicketShouldFailWhenTicketIsSoftDeleted() {
        Long ticketId = 100L;
        Long adminId = 1L;

        Ticket ticket = new Ticket("Deleted", "Desc", "OPEN");
        ticket.setDeletedAt(LocalDateTime.now().minusHours(2));

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title", "New Desc", "IN_PROGRESS", TicketCategory.PAYMENT, TicketPriority.HIGH
        );

        assertThrows(
                ResourceNotFoundException.class,
                () -> ticketService.updateTicket(ticketId, request, adminId, Role.ADMIN)
        );

        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void assignTicketShouldFailWhenTicketIsSoftDeleted() {
        Long ticketId = 100L;
        Long adminId = 1L;

        Ticket ticket = new Ticket("Deleted", "Desc", "OPEN");
        ticket.setDeletedAt(LocalDateTime.now().minusHours(2));

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        assertThrows(
                ResourceNotFoundException.class,
                () -> ticketService.assignTicket(ticketId, 30L, adminId, Role.ADMIN)
        );

        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void deleteTicketExceptionPropagation() {
        Long ticketId = 100L;
        Long adminId = 1L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        Ticket ticket = new Ticket("Title", "Desc", "OPEN");

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class))).thenThrow(new RuntimeException("DB error"));

        assertThrows(
                RuntimeException.class,
                () -> ticketService.deleteTicket(ticketId, adminId, Role.ADMIN)
        );
    }

    @Test
    void agentShouldNotAccessTicketAssignedToAnotherAgent() {
        // Arrange
        Long ticketId = 100L;
        Long assignedAgentId = 30L;
        Long anotherAgentId = 40L;

        User assignedAgent = mock(User.class);
        when(assignedAgent.getId()).thenReturn(assignedAgentId);

        Ticket ticket = new Ticket(
                "Technical issue",
                "Application is not responding.",
                "OPEN"
        );
        ticket.setAssignedTo(assignedAgent);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));

        // Act and Assert
        assertThrows(
                ForbiddenException.class,
                () -> ticketService.getTicketById(
                        ticketId,
                        anotherAgentId,
                        Role.AGENT
                )
        );

        verify(ticketRepository).findById(ticketId);
    }

    @Test
    void adminShouldAccessAnyTicket() {
        // Arrange
        Long ticketId = 100L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(10L);

        Ticket ticket = new Ticket(
                "Production issue",
                "Service is unavailable.",
                "OPEN"
        );
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));

        // Act
        TicketResponse response = ticketService.getTicketById(
                ticketId,
                99L,
                Role.ADMIN
        );

        // Assert
        assertEquals("Production issue", response.title());
        assertEquals(10L, response.createdBy());
        verify(ticketRepository).findById(ticketId);
    }

    @Test
    void adminShouldAssignTicketToAgentAndRecordAuditEvent() {
        // Arrange
        Long ticketId = 100L;
        Long adminId = 1L;
        Long agentId = 30L;
        Long customerId = 10L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        User agent = mock(User.class);
        when(agent.getId()).thenReturn(agentId);
        when(agent.getRole()).thenReturn(Role.AGENT);

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket(
                "Technical issue",
                "Application is not responding.",
                "OPEN"
        );
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findById(agentId))
                .thenReturn(Optional.of(agent));
        when(userRepository.findById(adminId))
                .thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        TicketResponse response = ticketService.assignTicket(
                ticketId,
                agentId,
                adminId,
                Role.ADMIN
        );

        // Assert
        assertEquals(agentId, response.assignedTo());
        assertEquals(customerId, response.createdBy());

        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(admin),
                eq("ASSIGNED"),
                isNull(),
                eq(agentId.toString())
        );
    }

    @Test
void adminShouldNotAssignTicketToNonAgent() {
    // Arrange
    Long ticketId = 100L;
    Long adminId = 1L;
    Long customerId = 20L;

    User customer = mock(User.class);
    when(customer.getId()).thenReturn(customerId);
    when(customer.getRole()).thenReturn(Role.CUSTOMER);

    Ticket ticket = new Ticket(
            "Technical issue",
            "Application is not responding.",
            "OPEN"
    );

    User creator = mock(User.class);
    when(creator.getId()).thenReturn(10L);
    ticket.setCreatedBy(creator);

    when(ticketRepository.findById(ticketId))
            .thenReturn(Optional.of(ticket));
    when(userRepository.findById(customerId))
            .thenReturn(Optional.of(customer));

    // Act and Assert
    assertThrows(
            IllegalArgumentException.class,
            () -> ticketService.assignTicket(
                    ticketId,
                    customerId,
                    adminId,
                    Role.ADMIN
            )
    );

    verify(ticketRepository, never()).save(any(Ticket.class));
    verifyNoInteractions(auditLogService);
}
@Test
void adminShouldNotAssignTicketToNonexistentAgent() {
    // Arrange
    Long ticketId = 100L;
    Long adminId = 1L;
    Long agentId = 999L;

    Ticket ticket = new Ticket(
            "Technical issue",
            "Application is not responding.",
            "OPEN"
    );

    User creator = mock(User.class);
    when(creator.getId()).thenReturn(10L);
    ticket.setCreatedBy(creator);

    when(ticketRepository.findById(ticketId))
            .thenReturn(Optional.of(ticket));
    when(userRepository.findById(agentId))
            .thenReturn(Optional.empty());

    // Act and Assert
    assertThrows(
            ResourceNotFoundException.class,
            () -> ticketService.assignTicket(
                    ticketId,
                    agentId,
                    adminId,
                    Role.ADMIN
            )
    );

    verify(ticketRepository, never()).save(any(Ticket.class));
    verifyNoInteractions(auditLogService);
}

@Test
void adminShouldNotAssignNonexistentTicket() {
    // Arrange
    Long ticketId = 999L;
    Long agentId = 30L;
    Long adminId = 1L;

    when(ticketRepository.findById(ticketId))
            .thenReturn(Optional.empty());

    // Act and Assert
    assertThrows(
            ResourceNotFoundException.class,
            () -> ticketService.assignTicket(
                    ticketId,
                    agentId,
                    adminId,
                    Role.ADMIN
            )
    );

    verify(ticketRepository).findById(ticketId);
    verify(userRepository, never()).findById(anyLong());
    verify(ticketRepository, never()).save(any(Ticket.class));
    verifyNoInteractions(auditLogService);
}

@Test
void customerShouldNotChangeTicketStatus() {
    // Arrange
    Long ticketId = 100L;
    Long customerId = 10L;

    User customer = mock(User.class);
    when(customer.getId()).thenReturn(customerId);

    Ticket ticket = new Ticket(
            "Cannot log in",
            "I cannot access my account.",
            "OPEN"
    );
    ticket.setCreatedBy(customer);

    when(ticketRepository.findById(ticketId))
            .thenReturn(Optional.of(ticket));

    UpdateTicketRequest request = new UpdateTicketRequest(
            "Cannot log in",
            "I cannot access my account.",
            "RESOLVED",
            TicketCategory.ACCOUNT_ACCESS,
            TicketPriority.HIGH
    );

    // Act and Assert
    assertThrows(
            ForbiddenException.class,
            () -> ticketService.updateTicket(
                    ticketId,
                    request,
                    customerId,
                    Role.CUSTOMER
            )
    );

    // The ticket must not be saved or audited.
    assertEquals("OPEN", ticket.getStatus());
    verify(ticketRepository, never()).save(any(Ticket.class));
    verifyNoInteractions(auditLogService);
}

@Test
void agentShouldUpdateTicketStatusAndRecordAuditEvent() {
    // Arrange
    Long ticketId = 100L;
    Long agentId = 30L;
    Long customerId = 10L;

    User customer = mock(User.class);
    when(customer.getId()).thenReturn(customerId);

    User agent = mock(User.class);
    when(agent.getId()).thenReturn(agentId);

    Ticket ticket = new Ticket(
            "Cannot log in",
            "I cannot access my account.",
            "OPEN"
    );
    ticket.setCreatedBy(customer);
    ticket.setAssignedTo(agent);

    when(ticketRepository.findById(ticketId))
            .thenReturn(Optional.of(ticket));
    when(userRepository.findById(agentId))
            .thenReturn(Optional.of(agent));
    when(ticketRepository.save(any(Ticket.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

    UpdateTicketRequest request = new UpdateTicketRequest(
            "Cannot log in",
            "Issue investigated by support.",
            "IN_PROGRESS",
            TicketCategory.ACCOUNT_ACCESS,
            TicketPriority.HIGH
    );

    // Act
    TicketResponse response = ticketService.updateTicket(
            ticketId,
            request,
            agentId,
            Role.AGENT
    );

    // Assert
    assertEquals("IN_PROGRESS", response.status());
    assertEquals("Issue investigated by support.", response.description());

    verify(ticketRepository).save(ticket);
    verify(auditLogService).recordAction(
            eq(ticket),
            eq(agent),
            eq("STATUS_CHANGED"),
            eq("OPEN"),
            eq("IN_PROGRESS")
    );
}


@Test
void customerShouldGetOnlyTheirOwnTickets() {
    // Arrange
    Long customerId = 10L;

    User customer = mock(User.class);
    when(customer.getId()).thenReturn(customerId);

    Ticket ticket = new Ticket(
            "My ticket",
            "I need technical support.",
            "OPEN"
    );
    ticket.setCreatedBy(customer);

    Pageable pageable = PageRequest.of(
            0,
            10,
            Sort.by(Sort.Direction.ASC, "createdAt")
    );

    when(ticketRepository.findAll(
            any(org.springframework.data.jpa.domain.Specification.class),
            any(Pageable.class)
    )).thenReturn(new PageImpl<>(List.of(ticket), pageable, 1));

    // Act
    PageResponse<TicketResponse> response = ticketService.getTickets(
            0,
            10,
            "createdAt",
            "asc",
            null,
            null,
            null,
            null,
            null,
            customerId,
            Role.CUSTOMER
    );

    // Assert
    assertEquals(1, response.content().size());
    assertEquals("My ticket", response.content().get(0).title());
    assertEquals(customerId, response.content().get(0).createdBy());

    verify(ticketRepository).findAll(
            any(org.springframework.data.jpa.domain.Specification.class),
            any(Pageable.class)
    );
}


    @Test
    void updateTicketShouldPreserveNullCategoryAndNotCallClassifier() {
        // Arrange
        Long ticketId = 101L;
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket(
                "Old Title",
                "Old Description",
                "OPEN"
        );
        ticket.setCategory(null);
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId))
                .thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated Title",
                "Updated Description",
                "OPEN",
                null,
                TicketPriority.LOW
        );

        // Act
        TicketResponse response = ticketService.updateTicket(
                ticketId,
                request,
                customerId,
                Role.CUSTOMER
        );

        // Assert
        assertEquals("Updated Title", response.title());
        assertEquals("Updated Description", response.description());
        assertEquals("OPEN", response.status());
        assertNull(response.category(), "Category should remain null when request category is null");
        assertEquals(TicketPriority.LOW, response.priority());

        verify(ticketRepository).save(ticket);
        verifyNoInteractions(categoryClassifier);
    }

    @Test
    void updateTicketShouldTransitionStatusWhenCategoryIsNull() {
        // Arrange
        Long ticketId = 102L;
        Long agentId = 20L;
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        User agent = mock(User.class);
        when(agent.getId()).thenReturn(agentId);

        Ticket ticket = new Ticket(
                "Login issue",
                "Unable to log into account",
                "OPEN"
        );
        ticket.setCategory(null);
        ticket.setPriority(TicketPriority.HIGH);
        ticket.setCreatedBy(customer);
        ticket.setAssignedTo(agent);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findById(agentId))
                .thenReturn(Optional.of(agent));
        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Login issue",
                "Unable to log into account",
                "IN_PROGRESS",
                null,
                TicketPriority.HIGH
        );

        // Act
        TicketResponse response = ticketService.updateTicket(
                ticketId,
                request,
                agentId,
                Role.AGENT
        );

        // Assert
        assertEquals("IN_PROGRESS", response.status());
        assertNull(response.category(), "Category should remain null during status transition");
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(agent),
                eq("STATUS_CHANGED"),
                eq("OPEN"),
                eq("IN_PROGRESS")
        );
        verifyNoInteractions(categoryClassifier);
    }

    @Test
    void updateTicketShouldPreserveExistingCategoryWhenRequestCategoryIsNull() {
        // Arrange
        Long ticketId = 103L;
        Long adminId = 1L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        User creator = mock(User.class);
        when(creator.getId()).thenReturn(10L);

        Ticket ticket = new Ticket(
                "Payment Failure",
                "Payment did not go through",
                "OPEN"
        );
        ticket.setCategory(TicketCategory.PAYMENT);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(creator);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findById(adminId))
                .thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Payment Failure - Urgent",
                "Payment did not go through on credit card",
                "OPEN",
                null,
                TicketPriority.URGENT
        );

        // Act
        TicketResponse response = ticketService.updateTicket(
                ticketId,
                request,
                adminId,
                Role.ADMIN
        );

        // Assert
        assertEquals("Payment Failure - Urgent", response.title());
        assertEquals("Payment did not go through on credit card", response.description());
        assertEquals(TicketCategory.PAYMENT, response.category(), "Existing category must be preserved when request category is null");
        assertEquals(TicketPriority.URGENT, response.priority());

        verify(ticketRepository).save(ticket);
        verifyNoInteractions(categoryClassifier);
    }

    @Test
    void updateTicketShouldUpdateCategoryWhenExplicitlyProvided() {
        // Arrange
        Long ticketId = 104L;
        Long adminId = 1L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        User creator = mock(User.class);
        when(creator.getId()).thenReturn(10L);

        Ticket ticket = new Ticket(
                "App Crash",
                "App crashes on launch",
                "OPEN"
        );
        ticket.setCategory(TicketCategory.GENERAL_QUERY);
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(creator);

        when(ticketRepository.findById(ticketId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findById(adminId))
                .thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "App Crash",
                "App crashes on launch",
                "OPEN",
                TicketCategory.BUG_REPORT,
                TicketPriority.HIGH
        );

        // Act
        TicketResponse response = ticketService.updateTicket(
                ticketId,
                request,
                adminId,
                Role.ADMIN
        );

        // Assert
        assertEquals(TicketCategory.BUG_REPORT, response.category(), "Category should be updated to explicit category provided in request");
        assertEquals(TicketPriority.HIGH, response.priority());

        verify(ticketRepository).save(ticket);
        verifyNoInteractions(categoryClassifier);
    }

    @Test
    void updateTicket_shouldRecordTitleChangedAuditEventWhenTitleChanges() {
        Long ticketId = 201L;
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Original Title", "Same Description", "OPEN");
        ticket.setCategory(TicketCategory.GENERAL_QUERY);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "Same Description",
                "OPEN",
                TicketCategory.GENERAL_QUERY,
                TicketPriority.MEDIUM
        );

        ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        verify(auditLogService).recordAction(
                eq(ticket),
                eq(customer),
                eq("TITLE_CHANGED"),
                eq("Original Title"),
                eq("New Title")
        );
        verify(auditLogService, never()).recordAction(any(), any(), eq("DESCRIPTION_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("CATEGORY_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("PRIORITY_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("STATUS_CHANGED"), any(), any());
    }

    @Test
    void updateTicket_shouldRecordDescriptionChangedAuditEventWhenDescriptionChanges() {
        Long ticketId = 202L;
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Same Title", "Original Description", "OPEN");
        ticket.setCategory(TicketCategory.GENERAL_QUERY);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Same Title",
                "New Description",
                "OPEN",
                TicketCategory.GENERAL_QUERY,
                TicketPriority.MEDIUM
        );

        ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        verify(auditLogService).recordAction(
                eq(ticket),
                eq(customer),
                eq("DESCRIPTION_CHANGED"),
                eq("Original Description"),
                eq("New Description")
        );
        verify(auditLogService, never()).recordAction(any(), any(), eq("TITLE_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("CATEGORY_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("PRIORITY_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("STATUS_CHANGED"), any(), any());
    }

    @Test
    void updateTicket_shouldRecordCategoryChangedAuditEventWhenCategoryChanges() {
        Long ticketId = 203L;
        Long adminId = 1L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        User creator = mock(User.class);
        when(creator.getId()).thenReturn(10L);

        Ticket ticket = new Ticket("Same Title", "Same Description", "OPEN");
        ticket.setCategory(TicketCategory.GENERAL_QUERY);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(creator);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Same Title",
                "Same Description",
                "OPEN",
                TicketCategory.PAYMENT,
                TicketPriority.MEDIUM
        );

        ticketService.updateTicket(ticketId, request, adminId, Role.ADMIN);

        verify(auditLogService).recordAction(
                eq(ticket),
                eq(admin),
                eq("CATEGORY_CHANGED"),
                eq("GENERAL_QUERY"),
                eq("PAYMENT")
        );
        verify(auditLogService, never()).recordAction(any(), any(), eq("TITLE_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("DESCRIPTION_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("PRIORITY_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("STATUS_CHANGED"), any(), any());
    }

    @Test
    void updateTicket_shouldRecordPriorityChangedAuditEventWhenPriorityChanges() {
        Long ticketId = 204L;
        Long adminId = 1L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        User creator = mock(User.class);
        when(creator.getId()).thenReturn(10L);

        Ticket ticket = new Ticket("Same Title", "Same Description", "OPEN");
        ticket.setCategory(TicketCategory.GENERAL_QUERY);
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(creator);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Same Title",
                "Same Description",
                "OPEN",
                TicketCategory.GENERAL_QUERY,
                TicketPriority.URGENT
        );

        ticketService.updateTicket(ticketId, request, adminId, Role.ADMIN);

        verify(auditLogService).recordAction(
                eq(ticket),
                eq(admin),
                eq("PRIORITY_CHANGED"),
                eq("LOW"),
                eq("URGENT")
        );
        verify(auditLogService, never()).recordAction(any(), any(), eq("TITLE_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("DESCRIPTION_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("CATEGORY_CHANGED"), any(), any());
        verify(auditLogService, never()).recordAction(any(), any(), eq("STATUS_CHANGED"), any(), any());
    }

    @Test
    void updateTicket_withNoFieldOrStatusChanges_recordsNoAuditEvent() {
        Long ticketId = 205L;
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Existing Title", "Existing Description", "OPEN");
        ticket.setCategory(TicketCategory.GENERAL_QUERY);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Existing Title",
                "Existing Description",
                "OPEN",
                TicketCategory.GENERAL_QUERY,
                TicketPriority.MEDIUM
        );

        ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        verify(ticketRepository).save(ticket);
        verifyNoInteractions(auditLogService);
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void updateTicket_withCombinedFieldAndStatusChanges_recordsAllAuditEvents() {
        Long ticketId = 206L;
        Long agentId = 30L;
        Long customerId = 10L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        User agent = mock(User.class);
        when(agent.getId()).thenReturn(agentId);

        Ticket ticket = new Ticket("Old Title", "Old Description", "OPEN");
        ticket.setCategory(TicketCategory.GENERAL_QUERY);
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(customer);
        ticket.setAssignedTo(agent);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(agentId)).thenReturn(Optional.of(agent));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "New Description",
                "IN_PROGRESS",
                TicketCategory.BUG_REPORT,
                TicketPriority.HIGH
        );

        ticketService.updateTicket(ticketId, request, agentId, Role.AGENT);

        verify(auditLogService).recordAction(
                eq(ticket),
                eq(agent),
                eq("TITLE_CHANGED"),
                eq("Old Title"),
                eq("New Title")
        );
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(agent),
                eq("DESCRIPTION_CHANGED"),
                eq("Old Description"),
                eq("New Description")
        );
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(agent),
                eq("CATEGORY_CHANGED"),
                eq("GENERAL_QUERY"),
                eq("BUG_REPORT")
        );
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(agent),
                eq("PRIORITY_CHANGED"),
                eq("LOW"),
                eq("HIGH")
        );
        verify(auditLogService).recordAction(
                eq(ticket),
                eq(agent),
                eq("STATUS_CHANGED"),
                eq("OPEN"),
                eq("IN_PROGRESS")
        );
    }

    // --- Ticket Stats Tests ---

    @Test
    void getTicketStats_admin_returnsPlatformWideStats() {
        TicketStatsResponse mockStats = new TicketStatsResponse(25L, 10L, 8L, 5L);
        when(ticketRepository.getTicketStatsForAdmin()).thenReturn(mockStats);

        TicketStatsResponse result = ticketService.getTicketStats(1L, Role.ADMIN);

        assertNotNull(result);
        assertEquals(25L, result.total());
        assertEquals(10L, result.open());
        assertEquals(8L, result.inProgress());
        assertEquals(5L, result.resolved());

        verify(ticketRepository).getTicketStatsForAdmin();
        verify(ticketRepository, never()).getTicketStatsForCustomer(any());
        verify(ticketRepository, never()).getTicketStatsForAgent(any());
    }

    @Test
    void getTicketStats_customer_returnsCustomerScopedStats() {
        Long customerId = 12L;
        TicketStatsResponse mockStats = new TicketStatsResponse(10L, 4L, 3L, 3L);
        when(ticketRepository.getTicketStatsForCustomer(customerId)).thenReturn(mockStats);

        TicketStatsResponse result = ticketService.getTicketStats(customerId, Role.CUSTOMER);

        assertNotNull(result);
        assertEquals(10L, result.total());
        assertEquals(4L, result.open());
        assertEquals(3L, result.inProgress());
        assertEquals(3L, result.resolved());

        verify(ticketRepository).getTicketStatsForCustomer(customerId);
        verify(ticketRepository, never()).getTicketStatsForAdmin();
        verify(ticketRepository, never()).getTicketStatsForAgent(any());
    }

    @Test
    void getTicketStats_agent_returnsAgentScopedStats() {
        Long agentId = 55L;
        TicketStatsResponse mockStats = new TicketStatsResponse(8L, 3L, 4L, 1L);
        when(ticketRepository.getTicketStatsForAgent(agentId)).thenReturn(mockStats);

        TicketStatsResponse result = ticketService.getTicketStats(agentId, Role.AGENT);

        assertNotNull(result);
        assertEquals(8L, result.total());
        assertEquals(3L, result.open());
        assertEquals(4L, result.inProgress());
        assertEquals(1L, result.resolved());

        verify(ticketRepository).getTicketStatsForAgent(agentId);
        verify(ticketRepository, never()).getTicketStatsForAdmin();
        verify(ticketRepository, never()).getTicketStatsForCustomer(any());
    }

    @Test
    void getTicketStats_emptyDataset_returnsZeroValues() {
        Long customerId = 99L;
        TicketStatsResponse emptyStats = new TicketStatsResponse(0L, 0L, 0L, 0L);
        when(ticketRepository.getTicketStatsForCustomer(customerId)).thenReturn(emptyStats);

        TicketStatsResponse result = ticketService.getTicketStats(customerId, Role.CUSTOMER);

        assertNotNull(result);
        assertEquals(0L, result.total());
        assertEquals(0L, result.open());
        assertEquals(0L, result.inProgress());
        assertEquals(0L, result.resolved());
    }

    @Test
    void getTicketStats_closedTicketsContributeToTotalOnly() {
        // total = 10, open = 3, inProgress = 2, resolved = 1; remaining 4 are CLOSED
        TicketStatsResponse statsWithClosed = new TicketStatsResponse(10L, 3L, 2L, 1L);
        when(ticketRepository.getTicketStatsForAdmin()).thenReturn(statsWithClosed);

        TicketStatsResponse result = ticketService.getTicketStats(1L, Role.ADMIN);

        assertNotNull(result);
        assertEquals(10L, result.total());
        assertEquals(3L, result.open());
        assertEquals(2L, result.inProgress());
        assertEquals(1L, result.resolved());
        // Verify active statuses sum to 6, with total at 10 (4 CLOSED tickets)
        assertEquals(6L, result.open() + result.inProgress() + result.resolved());
    }

    @Test
    void getTicketStats_unsupportedRole_throwsForbiddenException() {
        assertThrows(ForbiddenException.class, () ->
                ticketService.getTicketStats(1L, null)
        );
    }

    @Test
    void updateTicket_asCustomer_whenCategoryChangedToAnotherValue_throwsForbiddenException_withoutMutations() {
        Long ticketId = 301L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Current Title", "Current Description", "OPEN");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "New Description",
                "OPEN",
                TicketCategory.PAYMENT,
                TicketPriority.MEDIUM
        );

        ForbiddenException ex = assertThrows(
                ForbiddenException.class,
                () -> ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER)
        );

        assertEquals("Customers cannot change ticket category", ex.getMessage());
        assertEquals("Current Title", ticket.getTitle());
        assertEquals("Current Description", ticket.getDescription());
        assertEquals(TicketCategory.ACCOUNT_ACCESS, ticket.getCategory());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asCustomer_whenExistingCategoryClearedToNull_throwsForbiddenException_withoutMutations() {
        Long ticketId = 302L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Current Title", "Current Description", "OPEN");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "New Description",
                "OPEN",
                null,
                TicketPriority.MEDIUM
        );

        ForbiddenException ex = assertThrows(
                ForbiddenException.class,
                () -> ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER)
        );

        assertEquals("Customers cannot change ticket category", ex.getMessage());
        assertEquals(TicketCategory.ACCOUNT_ACCESS, ticket.getCategory());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asCustomer_whenNullCategoryChangedToNonNull_throwsForbiddenException_withoutMutations() {
        Long ticketId = 303L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Current Title", "Current Description", "OPEN");
        ticket.setCategory(null);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "New Description",
                "OPEN",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        ForbiddenException ex = assertThrows(
                ForbiddenException.class,
                () -> ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER)
        );

        assertEquals("Customers cannot change ticket category", ex.getMessage());
        assertNull(ticket.getCategory());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asCustomer_whenCategoryUnchanged_allowsTitleAndDescriptionUpdate() {
        Long ticketId = 304L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Old Title", "Old Description", "OPEN");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated Title",
                "Updated Description",
                "OPEN",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        TicketResponse response = ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        assertEquals("Updated Title", response.title());
        assertEquals("Updated Description", response.description());
        assertEquals(TicketCategory.ACCOUNT_ACCESS, ticket.getCategory());
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("TITLE_CHANGED"), eq("Old Title"), eq("Updated Title"));
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("DESCRIPTION_CHANGED"), eq("Old Description"), eq("Updated Description"));
    }

    @Test
    void updateTicket_asCustomer_whenCategoryRemainsNull_allowsTitleAndDescriptionUpdate() {
        Long ticketId = 305L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Old Title", "Old Description", "OPEN");
        ticket.setCategory(null);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated Title",
                "Updated Description",
                "OPEN",
                null,
                TicketPriority.MEDIUM
        );

        TicketResponse response = ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        assertEquals("Updated Title", response.title());
        assertEquals("Updated Description", response.description());
        assertNull(ticket.getCategory());
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("TITLE_CHANGED"), eq("Old Title"), eq("Updated Title"));
    }

    @Test
    void updateTicket_asCustomer_whenPriorityAltered_throwsForbiddenException_withoutMutations() {
        Long ticketId = 306L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Current Title", "Current Description", "OPEN");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "New Description",
                "OPEN",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.HIGH
        );

        ForbiddenException ex = assertThrows(
                ForbiddenException.class,
                () -> ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER)
        );

        assertEquals("Customers cannot change ticket priority", ex.getMessage());
        assertEquals(TicketPriority.MEDIUM, ticket.getPriority());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asCustomer_whenStatusAltered_throwsForbiddenException_withoutMutations() {
        Long ticketId = 307L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Current Title", "Current Description", "OPEN");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "New Description",
                "IN_PROGRESS",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        ForbiddenException ex = assertThrows(
                ForbiddenException.class,
                () -> ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER)
        );

        assertEquals("Customers cannot change ticket status", ex.getMessage());
        assertEquals("OPEN", ticket.getStatus());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asCustomer_whenTicketIsClosed_throwsForbiddenException_withoutMutations() {
        Long ticketId = 308L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Current Title", "Current Description", "CLOSED");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "New Title",
                "New Description",
                "CLOSED",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        ForbiddenException ex = assertThrows(
                ForbiddenException.class,
                () -> ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER)
        );

        assertEquals("Customers cannot edit closed tickets", ex.getMessage());
        assertEquals("Current Title", ticket.getTitle());
        assertEquals("Current Description", ticket.getDescription());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asCustomer_onAnotherCustomerTicket_throwsForbiddenException_withoutMutations() {
        Long ticketId = 309L;
        Long ownerId = 4L;
        Long nonOwnerCustomerId = 5L;

        User owner = mock(User.class);
        when(owner.getId()).thenReturn(ownerId);

        Ticket ticket = new Ticket("Owner Title", "Owner Description", "OPEN");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(owner);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Hacked Title",
                "Hacked Description",
                "OPEN",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        ForbiddenException ex = assertThrows(
                ForbiddenException.class,
                () -> ticketService.updateTicket(ticketId, request, nonOwnerCustomerId, Role.CUSTOMER)
        );

        assertEquals("You are not allowed to access this ticket", ex.getMessage());
        assertEquals("Owner Title", ticket.getTitle());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asCustomer_whenTicketIsOpen_allowsTitleAndDescriptionUpdate() {
        Long ticketId = 310L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Initial Open Title", "Initial Open Description", "OPEN");
        ticket.setCategory(TicketCategory.TECHNICAL_ISSUE);
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated Open Title",
                "Updated Open Description",
                "OPEN",
                TicketCategory.TECHNICAL_ISSUE,
                TicketPriority.LOW
        );

        TicketResponse response = ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        assertEquals("Updated Open Title", response.title());
        assertEquals("Updated Open Description", response.description());
        assertEquals("OPEN", response.status());
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("TITLE_CHANGED"), eq("Initial Open Title"), eq("Updated Open Title"));
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("DESCRIPTION_CHANGED"), eq("Initial Open Description"), eq("Updated Open Description"));
    }

    @Test
    void updateTicket_asCustomer_whenTicketIsInProgress_allowsTitleAndDescriptionUpdate() {
        Long ticketId = 311L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Initial InProgress Title", "Initial InProgress Description", "IN_PROGRESS");
        ticket.setCategory(TicketCategory.BUG_REPORT);
        ticket.setPriority(TicketPriority.HIGH);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated InProgress Title",
                "Updated InProgress Description",
                "IN_PROGRESS",
                TicketCategory.BUG_REPORT,
                TicketPriority.HIGH
        );

        TicketResponse response = ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        assertEquals("Updated InProgress Title", response.title());
        assertEquals("Updated InProgress Description", response.description());
        assertEquals("IN_PROGRESS", response.status());
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("TITLE_CHANGED"), eq("Initial InProgress Title"), eq("Updated InProgress Title"));
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("DESCRIPTION_CHANGED"), eq("Initial InProgress Description"), eq("Updated InProgress Description"));
    }

    @Test
    void updateTicket_asCustomer_whenTicketIsResolved_allowsTitleAndDescriptionUpdate() {
        Long ticketId = 312L;
        Long customerId = 5L;

        User customer = mock(User.class);
        when(customer.getId()).thenReturn(customerId);

        Ticket ticket = new Ticket("Initial Resolved Title", "Initial Resolved Description", "RESOLVED");
        ticket.setCategory(TicketCategory.FEATURE_REQUEST);
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(customer);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated Resolved Title",
                "Updated Resolved Description",
                "RESOLVED",
                TicketCategory.FEATURE_REQUEST,
                TicketPriority.LOW
        );

        TicketResponse response = ticketService.updateTicket(ticketId, request, customerId, Role.CUSTOMER);

        assertEquals("Updated Resolved Title", response.title());
        assertEquals("Updated Resolved Description", response.description());
        assertEquals("RESOLVED", response.status());
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("TITLE_CHANGED"), eq("Initial Resolved Title"), eq("Updated Resolved Title"));
        verify(auditLogService).recordAction(eq(ticket), eq(customer), eq("DESCRIPTION_CHANGED"), eq("Initial Resolved Description"), eq("Updated Resolved Description"));
    }

    @Test
    void updateTicket_asAdmin_onClosedTicket_allowsTitleOrDescriptionUpdateWithoutStatusChange() {
        Long ticketId = 313L;
        Long adminId = 1L;

        User admin = mock(User.class);
        when(admin.getId()).thenReturn(adminId);

        User creator = mock(User.class);
        when(creator.getId()).thenReturn(10L);

        Ticket ticket = new Ticket("Closed Title", "Closed Description", "CLOSED");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(creator);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Admin Appended Title",
                "Admin Appended Description",
                "CLOSED",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        TicketResponse response = ticketService.updateTicket(ticketId, request, adminId, Role.ADMIN);

        assertEquals("Admin Appended Title", response.title());
        assertEquals("Admin Appended Description", response.description());
        assertEquals("CLOSED", response.status());
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(eq(ticket), eq(admin), eq("TITLE_CHANGED"), eq("Closed Title"), eq("Admin Appended Title"));
    }

    @Test
    void updateTicket_asAgent_onAssignedClosedTicket_allowsTitleOrDescriptionUpdateWithoutStatusChange() {
        Long ticketId = 314L;
        Long agentId = 2L;

        User agent = mock(User.class);
        when(agent.getId()).thenReturn(agentId);

        User creator = mock(User.class);
        when(creator.getId()).thenReturn(10L);

        Ticket ticket = new Ticket("Closed Title", "Closed Description", "CLOSED");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setAssignedTo(agent);
        ticket.setCreatedBy(creator);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(agentId)).thenReturn(Optional.of(agent));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Agent Appended Title",
                "Agent Appended Description",
                "CLOSED",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        TicketResponse response = ticketService.updateTicket(ticketId, request, agentId, Role.AGENT);

        assertEquals("Agent Appended Title", response.title());
        assertEquals("Agent Appended Description", response.description());
        assertEquals("CLOSED", response.status());
        verify(ticketRepository).save(ticket);
        verify(auditLogService).recordAction(eq(ticket), eq(agent), eq("TITLE_CHANGED"), eq("Closed Title"), eq("Agent Appended Title"));
    }

    @Test
    void updateTicket_asAdmin_onClosedTicket_attemptingStatusChange_throwsIllegalArgumentException() {
        Long ticketId = 315L;
        Long adminId = 1L;

        Ticket ticket = new Ticket("Closed Title", "Closed Description", "CLOSED");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Closed Title",
                "Closed Description",
                "OPEN",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ticketService.updateTicket(ticketId, request, adminId, Role.ADMIN)
        );

        assertTrue(ex.getMessage().contains("Invalid ticket status transition"));
        assertEquals("CLOSED", ticket.getStatus());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateTicket_asAgent_onAssignedClosedTicket_attemptingStatusChange_throwsIllegalArgumentException() {
        Long ticketId = 316L;
        Long agentId = 2L;

        User agent = mock(User.class);
        when(agent.getId()).thenReturn(agentId);

        Ticket ticket = new Ticket("Closed Title", "Closed Description", "CLOSED");
        ticket.setCategory(TicketCategory.ACCOUNT_ACCESS);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setAssignedTo(agent);

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        UpdateTicketRequest request = new UpdateTicketRequest(
                "Closed Title",
                "Closed Description",
                "IN_PROGRESS",
                TicketCategory.ACCOUNT_ACCESS,
                TicketPriority.MEDIUM
        );

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ticketService.updateTicket(ticketId, request, agentId, Role.AGENT)
        );

        assertTrue(ex.getMessage().contains("Invalid ticket status transition"));
        assertEquals("CLOSED", ticket.getStatus());
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(auditLogService);
    }
}
