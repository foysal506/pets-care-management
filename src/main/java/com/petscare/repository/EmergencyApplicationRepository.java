package com.petscare.repository;

import com.petscare.entity.EmergencyApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EmergencyApplicationRepository extends JpaRepository<EmergencyApplication, Integer> {

    interface EmergencySummary {
        Integer getId();
        String getApplicantName();
        String getPhone();
        String getAnimalCategory();
        String getDescription();
        String getLocation();
        String getArea();
        Integer getAssignedRescueId();
        Integer getCustomerId();
        LocalDateTime getApplicationDate();
        boolean getHasImage();
    }

    List<EmergencyApplication> findAllByOrderByIdDesc();

    Optional<EmergencyApplication> findTopByApplicantNameIgnoreCaseAndPhoneOrderByIdDesc(String applicantName, String phone);

    @Query("SELECT e.id AS id, e.applicantName AS applicantName, e.phone AS phone, " +
           "e.animalCategory AS animalCategory, e.description AS description, " +
           "e.location AS location, e.area AS area, e.assignedRescueId AS assignedRescueId, " +
           "e.customerId AS customerId, e.applicationDate AS applicationDate, " +
           "(CASE WHEN e.imageBase64 IS NOT NULL AND LENGTH(e.imageBase64) > 5 THEN true ELSE false END) AS hasImage " +
           "FROM EmergencyApplication e ORDER BY e.id DESC")
    List<EmergencySummary> findAllSummariesOrderByIdDesc();

    @Query("SELECT e.id AS id, e.applicantName AS applicantName, e.phone AS phone, " +
           "e.animalCategory AS animalCategory, e.description AS description, " +
           "e.location AS location, e.area AS area, e.assignedRescueId AS assignedRescueId, " +
           "e.customerId AS customerId, e.applicationDate AS applicationDate, " +
           "(CASE WHEN e.imageBase64 IS NOT NULL AND LENGTH(e.imageBase64) > 5 THEN true ELSE false END) AS hasImage " +
           "FROM EmergencyApplication e WHERE e.id IN :ids")
    List<EmergencySummary> findSummariesByIds(@Param("ids") List<Integer> ids);

    @Query("SELECT e.id AS id, e.applicantName AS applicantName, e.phone AS phone, " +
           "e.animalCategory AS animalCategory, e.description AS description, " +
           "e.location AS location, e.area AS area, e.assignedRescueId AS assignedRescueId, " +
           "e.customerId AS customerId, e.applicationDate AS applicationDate, " +
           "(CASE WHEN e.imageBase64 IS NOT NULL AND LENGTH(e.imageBase64) > 5 THEN true ELSE false END) AS hasImage " +
           "FROM EmergencyApplication e WHERE e.customerId = :customerId " +
           "OR (:phone IS NOT NULL AND :phone <> '' AND e.customerId IS NULL AND e.phone = :phone) " +
           "ORDER BY e.id DESC")
    List<EmergencySummary> findCustomerRequests(@Param("customerId") Integer customerId, @Param("phone") String phone);
}
