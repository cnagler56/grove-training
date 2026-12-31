package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.MeetingSkip;

@Repository
public interface MeetingSkipRepository extends JpaRepository<MeetingSkip, Long> {

	List<MeetingSkip> findByEmployeeIdOrderByDueDateDescIdDesc(Long employeeId);

	@Modifying
	@Query("delete from MeetingSkip s where s.employeeId = :userId")
	void deleteByEmployeeId(@Param("userId") Long userId);
}
