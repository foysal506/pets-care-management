package com.petscare.repository;

import com.petscare.entity.Donation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface DonationRepository extends JpaRepository<Donation, Integer> {
    Optional<Donation> findByTransactionId(String transactionId);

    List<Donation> findAllByOrderByIdDesc();

    @Query("SELECT COALESCE(SUM(d.amount), 0) FROM Donation d WHERE LOWER(d.status) = 'successful'")
    Double sumSuccessfulDonations();
}
