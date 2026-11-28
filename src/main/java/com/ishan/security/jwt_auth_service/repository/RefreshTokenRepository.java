package com.ishan.security.jwt_auth_service.repository;

import java.util.Optional;
import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.ishan.security.jwt_auth_service.model.RefreshToken;
import jakarta.transaction.Transactional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByJti(String jti);

    @Modifying
    @Query("""
                UPDATE RefreshToken r SET r.revoked = true
                WHERE r.jti = :jti AND r.revoked = false AND r.expiresAt > :now
            """)
    int consume(@Param("jti") String jti, @Param("now") LocalDateTime now);

    @Modifying
    @Query("""
                UPDATE RefreshToken r
                SET r.revoked = true
                WHERE r.user.userId = :userId
            """)
    void revokeAllByUserId(Long userId);

    @Transactional
    @Modifying
    @Query("DELETE FROM RefreshToken r WHERE r.expiresAt <= CURRENT_TIMESTAMP")
    int deleteExpired();
}
