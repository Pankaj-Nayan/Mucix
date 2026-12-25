package com.mucix.mucix_backend.practice.repository;

import com.mucix.mucix_backend.practice.entity.PracticeSession;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PracticeSessionRepository extends JpaRepository<PracticeSession, Long> {

    @Query("select s from PracticeSession s join fetch s.audio where s.id = :id and s.user.id = :userId")
    Optional<PracticeSession> findOwnedById(Long id, Long userId);

    @Query("select s from PracticeSession s join fetch s.audio where s.user.id = :userId order by s.createdAt desc")
    List<PracticeSession> findAllByUser(Long userId);

    @Query("select s from PracticeSession s join fetch s.audio where s.user.id = :userId and s.audio.id = :audioId order by s.createdAt desc")
    List<PracticeSession> findAllByUserAndAudio(Long userId, Long audioId);

    @Query("select s from PracticeSession s join fetch s.audio where s.user.id = :userId order by s.createdAt desc")
    List<PracticeSession> findRecentByUser(Long userId, Pageable pageable);

    List<PracticeSession> findByAudioId(Long audioId);

    long countByUserId(Long userId);
}
