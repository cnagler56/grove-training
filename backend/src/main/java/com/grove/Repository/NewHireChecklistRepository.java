package com.grove.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.NewHireChecklist;

@Repository
public interface NewHireChecklistRepository extends JpaRepository<NewHireChecklist, Long> {

	@Modifying
	@Query("delete from NewHireChecklist c where c.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
