package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.TimeOffMessage;

@Repository
public interface TimeOffMessageRepository extends JpaRepository<TimeOffMessage, Long> {

	List<TimeOffMessage> findByRequestIdOrderByIdAsc(Long requestId);

	/** The messages on every request this person made. Run it before deleting the requests. */
	@Modifying
	@Query("delete from TimeOffMessage n where n.requestId in (select r.id from TimeOffRequest r where r.userId = :userId)")
	void deleteOnRequestsOf(@Param("userId") Long userId);
}
