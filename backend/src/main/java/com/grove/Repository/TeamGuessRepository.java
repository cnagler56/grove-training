package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.TeamGuess;

@Repository
public interface TeamGuessRepository extends JpaRepository<TeamGuess, Long> {

	List<TeamGuess> findByYear(Integer year);

	boolean existsByYearAndUserId(Integer year, Long userId);

	/** A deleted account's guesses, and the guesses that picked them. */
	@Modifying
	@Query("delete from TeamGuess g where g.userId = :userId or g.pickedId = :userId")
	void deleteByPerson(@Param("userId") Long userId);
}
