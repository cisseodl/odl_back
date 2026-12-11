package com.odc.aws_learning.app.repository;

import com.odc.aws_learning.app.entity.ActivityLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long>, JpaSpecificationExecutor<ActivityLog> {

    @Query("SELECT al FROM ActivityLog al WHERE al.actorId = :userId OR al.user.id = :userId ORDER BY al.createdAt DESC")
    List<ActivityLog> findByUserIdOrderByCreatedAtDesc(@Param("userId") Long userId, Pageable pageable);

    List<ActivityLog> findByOrderByCreatedAtDesc(Pageable pageable);

    @Query("SELECT al FROM ActivityLog al WHERE al.actorId = :userId OR al.user.id = :userId ORDER BY al.createdAt DESC")
    List<ActivityLog> findLatestByActorOrUserId(@Param("userId") Long userId, Pageable pageable);

    Optional<ActivityLog> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    @Query("SELECT COUNT(DISTINCT COALESCE(al.actorId, al.user.id)) FROM ActivityLog al WHERE al.createdAt > :date AND COALESCE(al.actorId, al.user.id) IS NOT NULL")
    long countDistinctUserByCreatedAtAfter(@Param("date") LocalDateTime date);

    @Query("SELECT COUNT(DISTINCT COALESCE(al.actorId, al.user.id)) FROM ActivityLog al WHERE al.createdAt BETWEEN :start AND :end AND COALESCE(al.actorId, al.user.id) IS NOT NULL")
    long countDistinctUserByCreatedAtBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /**
     * Détache la référence FK vers User sans jamais détruire les logs d'audit (conservation immuable).
     */
    @Modifying
    @Query("UPDATE ActivityLog al SET al.user = null WHERE al.user.id = :userId")
    int detachUser(@Param("userId") Long userId);
}
