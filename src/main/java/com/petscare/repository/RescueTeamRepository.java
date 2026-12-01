package com.petscare.repository;

import com.petscare.entity.RescueTeam;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RescueTeamRepository extends JpaRepository<RescueTeam, Integer> {
    Optional<RescueTeam> findByUsername(String username);

    List<RescueTeam> findAllByOrderByIdDesc();

    List<RescueTeam> findByLocationContainingIgnoreCaseAndStatus(String location, String status);
}
