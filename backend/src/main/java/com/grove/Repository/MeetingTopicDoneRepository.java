package com.grove.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.MeetingTopicDone;

@Repository
public interface MeetingTopicDoneRepository extends JpaRepository<MeetingTopicDone, Long> {

	@Modifying
	@Query("delete from MeetingTopicDone d where d.topicId = :topicId")
	void deleteByTopicId(@Param("topicId") Long topicId);

	@Modifying
	@Query("delete from MeetingTopicDone d where d.employeeId = :userId")
	void deleteByEmployeeId(@Param("userId") Long userId);
}
