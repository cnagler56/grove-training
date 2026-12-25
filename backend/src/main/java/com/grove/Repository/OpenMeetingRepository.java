package com.grove.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.grove.Domain.OpenMeeting;

@Repository
public interface OpenMeetingRepository extends JpaRepository<OpenMeeting, Long> {

	/** Fine if there isn't one. */
	@Modifying
	@Transactional
	@Query("delete from OpenMeeting o where o.employeeId = :userId")
	void deleteByEmployeeId(@Param("userId") Long userId);
}
