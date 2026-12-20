package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.EmployeeMeeting;

@Repository
public interface EmployeeMeetingRepository extends JpaRepository<EmployeeMeeting, Long> {

	/** The latest meeting for an employee under one of the assignments they've had. */
	interface Latest {
		Long getEmployeeId();
		Long getAssignmentId();
		LocalDate getLastDate();
	}

	@Query("""
		select m.employeeId as employeeId, m.assignmentId as assignmentId, max(m.date) as lastDate
		from EmployeeMeeting m group by m.employeeId, m.assignmentId""")
	List<Latest> latest();

	List<EmployeeMeeting> findByEmployeeIdOrderByDateDescIdDesc(Long employeeId);

	Optional<EmployeeMeeting> findByEmployeeIdAndDate(Long employeeId, LocalDate date);

	boolean existsByAssignmentId(Long assignmentId);

	@Modifying
	@Query("delete from EmployeeMeeting m where m.employeeId = :userId")
	void deleteByEmployeeId(@Param("userId") Long userId);
}
