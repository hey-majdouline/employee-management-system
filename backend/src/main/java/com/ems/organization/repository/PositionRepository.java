package com.ems.organization.repository;

import com.ems.organization.entity.Position;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PositionRepository extends JpaRepository<Position, Long> {

    Optional<Position> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByTitleIgnoreCase(String title);

    List<Position> findAllByOrderByTitleAsc();

    List<Position> findByActiveTrueOrderByTitleAsc();
}
