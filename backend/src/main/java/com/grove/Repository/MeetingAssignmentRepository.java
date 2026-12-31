package com.grove.Repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.MeetingAssignment;

@Repository
public interface MeetingAssignmentRepository extends JpaRepository<MeetingAssignment, Long> {

	List<MeetingAssignment> findByEndedAtIsNull();

	List<MeetingAssignment> findByEndedAtIsNotNull();

	Optional<MeetingAssignment> findFirstByEmployeeIdAndEndedAtIsNull(Long employeeId);

	/** The current one, or the last one if they've all ended. */
	Optional<MeetingAssignment> findFirstByEmployeeIdOrderByIdDesc(Long employeeId);

	@Modifying
	@Query("delete from MeetingAssignment a where a.employeeId = :userId")
	void deleteByEmployeeId(@Param("userId") Long userId);
}
