package com.mucix.mucix_backend.evaluation.controller;

import com.mucix.mucix_backend.common.dto.ApiResponse;
import com.mucix.mucix_backend.evaluation.dto.EvaluationResponse;
import com.mucix.mucix_backend.evaluation.service.EvaluationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/evaluation")
public class EvaluationController {

    private final EvaluationService evaluationService;

    public EvaluationController(EvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    @PostMapping("/evaluate/{sessionId}")
    public ResponseEntity<ApiResponse<EvaluationResponse>> evaluate(@PathVariable Long sessionId) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Evaluation requested", evaluationService.evaluate(sessionId)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<EvaluationResponse>>> getUserEvaluations() {
        return ResponseEntity.ok(ApiResponse.success(evaluationService.getUserEvaluations()));
    }

    @GetMapping("/{evaluationId}")
    public ResponseEntity<ApiResponse<EvaluationResponse>> getEvaluation(@PathVariable Long evaluationId) {
        return ResponseEntity.ok(ApiResponse.success(evaluationService.getEvaluation(evaluationId)));
    }

    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ApiResponse<List<EvaluationResponse>>> getSessionEvaluations(@PathVariable Long sessionId) {
        return ResponseEntity.ok(ApiResponse.success(evaluationService.getSessionEvaluations(sessionId)));
    }
}
