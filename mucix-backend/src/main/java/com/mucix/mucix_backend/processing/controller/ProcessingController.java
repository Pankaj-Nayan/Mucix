package com.mucix.mucix_backend.processing.controller;

import com.mucix.mucix_backend.common.dto.ApiResponse;
import com.mucix.mucix_backend.common.web.FileResponses;
import com.mucix.mucix_backend.processing.dto.ProcessingJobResponse;
import com.mucix.mucix_backend.processing.dto.ProcessingResultsResponse;
import com.mucix.mucix_backend.processing.service.ProcessingService;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/processing")
public class ProcessingController {

    private final ProcessingService processingService;

    public ProcessingController(ProcessingService processingService) {
        this.processingService = processingService;
    }

    @PostMapping("/separate/{audioId}")
    public ResponseEntity<ApiResponse<ProcessingJobResponse>> separate(@PathVariable Long audioId) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Audio separation started", processingService.separate(audioId)));
    }

    @GetMapping("/status/{jobId}")
    public ResponseEntity<ApiResponse<ProcessingJobResponse>> getStatus(@PathVariable Long jobId) {
        return ResponseEntity.ok(ApiResponse.success(processingService.getStatus(jobId)));
    }

    @GetMapping("/results/{jobId}")
    public ResponseEntity<ApiResponse<ProcessingResultsResponse>> getResults(@PathVariable Long jobId) {
        return ResponseEntity.ok(ApiResponse.success(processingService.getResults(jobId)));
    }

    @GetMapping("/audio/{audioId}/jobs")
    public ResponseEntity<ApiResponse<List<ProcessingJobResponse>>> getJobsForAudio(@PathVariable Long audioId) {
        return ResponseEntity.ok(ApiResponse.success(processingService.getJobsForAudio(audioId)));
    }

    @GetMapping("/jobs/{jobId}/stems/{stem}")
    public ResponseEntity<Resource> downloadStem(@PathVariable Long jobId, @PathVariable String stem,
                                                 @RequestParam(value = "download", defaultValue = "false") boolean download) {
        return FileResponses.stream(processingService.openStem(jobId, stem), download);
    }
}
