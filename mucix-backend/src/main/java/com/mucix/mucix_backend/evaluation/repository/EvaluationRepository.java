package com.mucix.mucix_backend.evaluation.repository;

import com.mucix.mucix_backend.evaluation.entity.Evaluation;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EvaluationRepository extends JpaRepository<Evaluation, Long> {

    @Query("select e from Evaluation e join fetch e.session s join fetch s.audio where e.id = :id and s.user.id = :userId")
    Optional<Evaluation> findOwnedById(Long id, Long userId);

    @Query("select e from Evaluation e join fetch e.session s join fetch s.audio where s.id = :sessionId order by e.createdAt desc")
    List<Evaluation> findBySessionIdOrderByCreatedAtDesc(Long sessionId);

    @Query("select e from Evaluation e join fetch e.session s join fetch s.audio where s.user.id = :userId order by e.createdAt desc")
    List<Evaluation> findAllByUser(Long userId);

    @Query("select e from Evaluation e join fetch e.session s join fetch s.audio where s.user.id = :userId order by e.createdAt desc")
    List<Evaluation> findRecentByUser(Long userId, Pageable pageable);

    @Query("select e from Evaluation e where e.session.id in :sessionIds order by e.createdAt desc")
    List<Evaluation> findBySessionIds(Collection<Long> sessionIds);

    boolean existsBySessionIdAndStatusIn(Long sessionId, Collection<ProcessingStatus> statuses);

    List<Evaluation> findByStatusIn(Collection<ProcessingStatus> statuses);

    @Query("select count(e) from Evaluation e where e.session.user.id = :userId and e.status = :status")
    long countByUserAndStatus(Long userId, ProcessingStatus status);

    @Query("select avg(e.overallScore) from Evaluation e where e.session.user.id = :userId and e.status = 'COMPLETED'")
    Double averageOverallScore(Long userId);

    List<Evaluation> findBySessionId(Long sessionId);
}
