package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.TimeOffNote;

@Repository
public interface TimeOffNoteRepository extends JpaRepository<TimeOffNote, Long> {

	List<TimeOffNote> findByRequestIdOrderByIdAsc(Long requestId);

	/** The notes on every request this person made. Run it before deleting the requests. */
	@Modifying
	@Query("delete from TimeOffNote n where n.requestId in (select r.id from TimeOffRequest r where r.userId = :userId)")
	void deleteOnRequestsOf(@Param("userId") Long userId);
}
