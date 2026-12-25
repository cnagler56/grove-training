package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.MeetingGoal;

@Repository
public interface MeetingGoalRepository extends JpaRepository<MeetingGoal, Long> {

	List<MeetingGoal> findByEmployeeIdOrderByIdAsc(Long employeeId);

	/** Everyone's goals still running on this day. */
	List<MeetingGoal> findByStoppedOnIsNullAndReachByGreaterThanEqualOrderByIdAsc(LocalDate today);

	@Modifying
	@Query("delete from MeetingGoal g where g.employeeId = :userId")
	void deleteByEmployeeId(@Param("userId") Long userId);
}
