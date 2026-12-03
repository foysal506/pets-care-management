package com.petscare.repository;

import com.petscare.entity.Treatment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TreatmentRepository extends JpaRepository<Treatment, Integer> {
    List<Treatment> findAllByOrderByIdDesc();

    Optional<Treatment> findByEmergencyAppId(Integer emergencyAppId);

    List<Treatment> findByEmergencyAppIdIn(Collection<Integer> emergencyAppIds);

    List<Treatment> findByRescueId(Integer rescueId);

    List<Treatment> findByRescueIdOrderByEmergencyAppIdDesc(Integer rescueId);

    List<Treatment> findByDoctorId(Integer doctorId);

    List<Treatment> findByDoctorIdOrderByIdDesc(Integer doctorId);

    @Query("SELECT t FROM Treatment t WHERE LOWER(t.status) IN ('awaiting doctor', 'rescued', 'under treatment', 'rescuerequested') ORDER BY t.emergencyAppId DESC")
    List<Treatment> findDoctorQueueCases();

    @Query("SELECT COUNT(t) FROM Treatment t WHERE LOWER(t.status) = 'completed'")
    long countCompleted();
}
