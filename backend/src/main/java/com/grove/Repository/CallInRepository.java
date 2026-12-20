package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.CallIn;

@Repository
public interface CallInRepository extends JpaRepository<CallIn, Long> {

	List<CallIn> findAllByOrderByDateDescIdDesc();

	List<CallIn> findByUserIdOrderByDateDescIdDesc(Long userId);

	boolean existsByUserIdAndDate(Long userId, LocalDate date);

	long countByUserIdAndDateBetween(Long userId, LocalDate from, LocalDate to);

	@Modifying
	@Query("delete from CallIn c where c.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
