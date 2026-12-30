package com.grove.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.TemplateMod;

@Repository
public interface TemplateModRepository extends JpaRepository<TemplateMod, Integer> {

	@Modifying
	@Query("delete from TemplateMod t where t.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
