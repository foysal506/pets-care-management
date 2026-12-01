package com.petscare.repository;

import com.petscare.entity.Pet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PetRepository extends JpaRepository<Pet, Integer> {
    List<Pet> findTop5ByOrderByIdAsc();
}
