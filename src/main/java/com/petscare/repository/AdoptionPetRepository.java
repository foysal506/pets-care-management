package com.petscare.repository;

import com.petscare.entity.AdoptionPet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface AdoptionPetRepository extends JpaRepository<AdoptionPet, Integer> {

    interface PetNameProjection {
        Integer getId();
        String getName();
    }

    interface AdoptionPetSummary {
        Integer getId();
        String getName();
        String getCategory();
        String getDescription();
        String getStatus();
        LocalDateTime getAddedDate();
        boolean getHasImage();
    }

    List<AdoptionPet> findAllByOrderByIdDesc();

    @Query("SELECT p.id AS id, p.name AS name FROM AdoptionPet p WHERE p.id IN :ids")
    List<PetNameProjection> findNamesByIds(@Param("ids") List<Integer> ids);

    @Query("SELECT p.id AS id, p.name AS name, p.category AS category, p.description AS description, " +
           "p.status AS status, p.addedDate AS addedDate, " +
           "(CASE WHEN p.imageBase64 IS NOT NULL AND LENGTH(p.imageBase64) > 5 THEN true ELSE false END) AS hasImage " +
           "FROM AdoptionPet p ORDER BY p.id DESC")
    List<AdoptionPetSummary> findAllSummariesOrderByIdDesc();
}
