package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.Conversation;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, Long> {

	/** Everything this person may read: never one about themselves. */
	List<Conversation> findByEmployeeIdNotOrderByDateDescIdDesc(Long viewerId);

	@Modifying
	@Query("delete from Conversation c where c.employeeId = :employeeId")
	void deleteByEmployeeId(@Param("employeeId") Long employeeId);
}
