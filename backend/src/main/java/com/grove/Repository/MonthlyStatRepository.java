package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.grove.Domain.MonthlyStat;

@Repository
public interface MonthlyStatRepository extends JpaRepository<MonthlyStat, Long> {

	List<MonthlyStat> findByMonthStart(LocalDate monthStart);

	@Modifying
	@Transactional
	@Query("delete from MonthlyStat s where s.monthStart = :month")
	void deleteMonth(@Param("month") LocalDate month);
}
