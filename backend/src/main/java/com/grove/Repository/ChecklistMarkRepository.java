package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.ChecklistMark;

@Repository
public interface ChecklistMarkRepository extends JpaRepository<ChecklistMark, Long> {

	List<ChecklistMark> findByUserId(Long userId);

	boolean existsByUserIdAndItemKey(Long userId, String itemKey);

	@Modifying
	@Query("delete from ChecklistMark m where m.userId = :userId and m.itemKey = :itemKey")
	void unmark(@Param("userId") Long userId, @Param("itemKey") String itemKey);

	@Modifying
	@Query("delete from ChecklistMark m where m.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
