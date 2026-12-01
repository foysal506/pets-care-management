package com.petscare.repository;

import com.petscare.entity.Employee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Integer> {
    Optional<Employee> findByUsername(String username);

    List<Employee> findByRoleAndSpecialty(String role, String specialty);

    List<Employee> findByRoleIgnoreCaseOrderByIdDesc(String role);

    @Query("SELECT COUNT(e) FROM Employee e WHERE LOWER(e.role) = 'doctor'")
    long countDoctors();
}
