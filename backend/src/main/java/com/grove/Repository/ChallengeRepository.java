package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.Challenge;

@Repository
public interface ChallengeRepository extends JpaRepository<Challenge, Long> {

	List<Challenge> findByFinishedAtIsNullAndStartDateLessThanEqual(LocalDate day);

	@Modifying
	@Query("delete from Challenge c where c.createdBy = :userId")
	void deleteByCreatedBy(@Param("userId") Long userId);
}
