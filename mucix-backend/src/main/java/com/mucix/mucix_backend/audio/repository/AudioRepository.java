package com.mucix.mucix_backend.audio.repository;

import com.mucix.mucix_backend.audio.entity.Audio;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AudioRepository extends JpaRepository<Audio, Long> {

    List<Audio> findByOwnerIdOrderByCreatedAtDesc(Long ownerId);

    Optional<Audio> findByIdAndOwnerId(Long id, Long ownerId);

    long countByOwnerId(Long ownerId);
}
