package com.mucix.mucix_backend.audio.controller;

import com.mucix.mucix_backend.audio.dto.AudioResponse;
import com.mucix.mucix_backend.audio.service.AudioService;
import com.mucix.mucix_backend.common.dto.ApiResponse;
import com.mucix.mucix_backend.common.web.FileResponses;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/audio")
public class AudioController {

    private final AudioService audioService;

    public AudioController(AudioService audioService) {
        this.audioService = audioService;
    }

    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<AudioResponse>> upload(@RequestParam("file") MultipartFile file,
                                                             @RequestParam(value = "title", required = false) String title) {
        AudioResponse response = audioService.upload(file, title);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Audio uploaded successfully", response));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AudioResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(audioService.getById(id)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<AudioResponse>>> getAll(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "status", required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(audioService.getAll(search, status)));
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id,
                                         @RequestParam(value = "download", defaultValue = "false") boolean download) {
        return FileResponses.stream(audioService.openFile(id), download);
    }

    @PostMapping("/{id}/analyze")
    public ResponseEntity<ApiResponse<AudioResponse>> reanalyze(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Analysis requested", audioService.requestReanalysis(id)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        audioService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
