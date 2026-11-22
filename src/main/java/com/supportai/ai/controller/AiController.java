package com.supportai.ai.controller;

import com.supportai.ai.TicketCategoryClassifier;
import com.supportai.ai.TicketPriorityClassifier;
import com.supportai.ai.dto.AiHealthResponse;
import com.supportai.ai.dto.ClassifyTicketRequest;
import com.supportai.ai.dto.ClassifyTicketResponse;
import com.supportai.ai.dto.SuggestTicketPriorityRequest;
import com.supportai.ai.dto.SuggestTicketPriorityResponse;
import com.supportai.ai.service.AiHealthService;
import com.supportai.ticket.entity.TicketCategory;
import com.supportai.ticket.entity.TicketPriority;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final TicketCategoryClassifier categoryClassifier;
    private final TicketPriorityClassifier priorityClassifier;
    private final AiHealthService aiHealthService;

    @Autowired
    public AiController(
            TicketCategoryClassifier categoryClassifier,
            TicketPriorityClassifier priorityClassifier,
            @Autowired(required = false) AiHealthService aiHealthService
    ) {
        this.categoryClassifier = categoryClassifier;
        this.priorityClassifier = priorityClassifier;
        this.aiHealthService = aiHealthService;
    }

    public AiController(
            TicketCategoryClassifier categoryClassifier,
            TicketPriorityClassifier priorityClassifier
    ) {
        this(categoryClassifier, priorityClassifier, null);
    }

    @GetMapping("/health")
    public ResponseEntity<AiHealthResponse> health() {
        if (aiHealthService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(AiHealthResponse.down(false, false, "unknown", "UNKNOWN", "AI health service is unavailable"));
        }
        return aiHealthService.checkHealth();
    }

    @PostMapping("/classify")
    public ClassifyTicketResponse classify(
            @Valid @RequestBody ClassifyTicketRequest request
    ) {
        TicketCategory category = categoryClassifier.classify(
                request.title(),
                request.description()
        );

        return new ClassifyTicketResponse(category);
    }

    @PostMapping("/suggest-priority")
    public SuggestTicketPriorityResponse suggestPriority(
            @Valid @RequestBody SuggestTicketPriorityRequest request
    ) {
        TicketPriority priority = priorityClassifier.classifyPriority(
                request.title(),
                request.description()
        );

        return new SuggestTicketPriorityResponse(priority);
    }
}
