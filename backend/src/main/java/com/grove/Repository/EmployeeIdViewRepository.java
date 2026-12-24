package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.EmployeeIdView;

@Repository
public interface EmployeeIdViewRepository extends JpaRepository<EmployeeIdView, Long> {

	List<EmployeeIdView> findTop20ByUserIdOrderByIdDesc(Long userId);

	@Modifying
	@Query("delete from EmployeeIdView v where v.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
