package com.pulsewiki.auth.repository;

import com.pulsewiki.auth.model.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByEmailIgnoreCase(String email);

    @Query(value = "SELECT department_id FROM user_departments WHERE user_id = :userId", nativeQuery = true)
    List<UUID> findDepartmentIdsByUserId(@Param("userId") UUID userId);
}
