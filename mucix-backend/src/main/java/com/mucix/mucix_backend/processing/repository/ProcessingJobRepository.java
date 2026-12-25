package com.mucix.mucix_backend.processing.repository;

import com.mucix.mucix_backend.processing.entity.ProcessingJob;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProcessingJobRepository extends JpaRepository<ProcessingJob, Long> {

    @Query("select j from ProcessingJob j where j.id = :jobId and j.audio.owner.id = :ownerId")
    Optional<ProcessingJob> findOwnedById(Long jobId, Long ownerId);

    List<ProcessingJob> findByAudioIdOrderByCreatedAtDesc(Long audioId);

    /** All jobs of a user's songs, newest first (used to attach the latest job to each song). */
    @Query("select j from ProcessingJob j where j.audio.owner.id = :ownerId order by j.createdAt desc, j.id desc")
    List<ProcessingJob> findAllByOwner(Long ownerId);

    boolean existsByAudioIdAndStatusIn(Long audioId, Collection<ProcessingStatus> statuses);

    /** Latest completed job of a song, with its stems. */
    @EntityGraph(attributePaths = "stems")
    Optional<ProcessingJob> findFirstByAudioIdAndStatusOrderByCompletedAtDesc(Long audioId, ProcessingStatus status);

    List<ProcessingJob> findByStatusIn(Collection<ProcessingStatus> statuses);

    @Query("select count(j) from ProcessingJob j where j.audio.owner.id = :ownerId and j.status = :status")
    long countByOwnerAndStatus(Long ownerId, ProcessingStatus status);

    @Query("select j from ProcessingJob j join fetch j.audio a where a.owner.id = :ownerId order by j.createdAt desc")
    List<ProcessingJob> findRecentByOwner(Long ownerId, org.springframework.data.domain.Pageable pageable);
}
