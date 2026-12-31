package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.ChallengeEntry;

@Repository
public interface ChallengeEntryRepository extends JpaRepository<ChallengeEntry, Long> {

	List<ChallengeEntry> findByChallengeIdOrderByIdAsc(Long challengeId);

	@Modifying
	@Query("delete from ChallengeEntry e where e.challengeId = :challengeId")
	void deleteByChallengeId(@Param("challengeId") Long challengeId);

	@Modifying
	@Query("delete from ChallengeEntry e where e.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);

	/** Everyone's entries in the challenges this person made. */
	@Modifying
	@Query("delete from ChallengeEntry e where e.challengeId in (select c.id from Challenge c where c.createdBy = :userId)")
	void deleteForCreator(@Param("userId") Long userId);
}
