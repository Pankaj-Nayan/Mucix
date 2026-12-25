package com.mucix.mucix_backend.practice.controller;

import com.mucix.mucix_backend.common.dto.ApiResponse;
import com.mucix.mucix_backend.common.web.FileResponses;
import com.mucix.mucix_backend.practice.dto.PracticeSessionRequest;
import com.mucix.mucix_backend.practice.dto.PracticeSessionResponse;
import com.mucix.mucix_backend.practice.service.PracticeService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/practice")
public class PracticeController {

    private final PracticeService practiceService;

    public PracticeController(PracticeService practiceService) {
        this.practiceService = practiceService;
    }

    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<PracticeSessionResponse>> createSession(
            @Valid @RequestBody PracticeSessionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Practice session created", practiceService.createSession(request)));
    }

    @GetMapping("/sessions/{id}")
    public ResponseEntity<ApiResponse<PracticeSessionResponse>> getSession(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(practiceService.getSession(id)));
    }

    @GetMapping("/sessions")
    public ResponseEntity<ApiResponse<List<PracticeSessionResponse>>> getUserSessions(
            @RequestParam(value = "audioId", required = false) Long audioId) {
        return ResponseEntity.ok(ApiResponse.success(practiceService.getUserSessions(audioId)));
    }

    @PostMapping("/sessions/{id}/recording")
    public ResponseEntity<ApiResponse<PracticeSessionResponse>> uploadRecording(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "durationSeconds", required = false) Double durationSeconds,
            @RequestParam(value = "startOffsetSeconds", required = false) Double startOffsetSeconds) {
        return ResponseEntity.ok(ApiResponse.success("Recording saved",
                practiceService.saveRecording(id, file, durationSeconds, startOffsetSeconds)));
    }

    @GetMapping("/sessions/{id}/recording")
    public ResponseEntity<Resource> downloadRecording(@PathVariable Long id,
                                                      @RequestParam(value = "download", defaultValue = "false") boolean download) {
        return FileResponses.stream(practiceService.openRecording(id), download);
    }

    @PutMapping("/sessions/{id}/complete")
    public ResponseEntity<ApiResponse<PracticeSessionResponse>> completeSession(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Practice session completed", practiceService.completeSession(id)));
    }

    @PutMapping("/sessions/{id}/cancel")
    public ResponseEntity<ApiResponse<PracticeSessionResponse>> cancelSession(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Practice session cancelled", practiceService.cancelSession(id)));
    }
}
