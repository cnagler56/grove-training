package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.Termination;

@Repository
public interface TerminationRepository extends JpaRepository<Termination, Long> {

	List<Termination> findByUserIdOrderByIdDesc(Long userId);

	@Modifying
	@Query("delete from Termination e where e.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
