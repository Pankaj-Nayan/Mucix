package com.mucix.mucix_backend.processing.repository;

import com.mucix.mucix_backend.processing.entity.AudioStem;
import com.mucix.mucix_backend.processing.entity.StemType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AudioStemRepository extends JpaRepository<AudioStem, Long> {

    Optional<AudioStem> findByJobIdAndStemType(Long jobId, StemType stemType);
}
