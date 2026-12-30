package com.grove.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.TemplateNote;

@Repository
public interface TemplateNoteRepository extends JpaRepository<TemplateNote, Long> {

	@Modifying
	@Query("delete from TemplateNote t where t.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
