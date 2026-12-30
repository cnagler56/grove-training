package com.grove.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.TemplateShift;

@Repository
public interface TemplateShiftRepository extends JpaRepository<TemplateShift, Long> {

	@Modifying
	@Query("delete from TemplateShift t where t.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
