package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.DailyStat;

@Repository
public interface DailyStatRepository extends JpaRepository<DailyStat, Long> {

	List<DailyStat> findByDateBetween(LocalDate from, LocalDate to);

	boolean existsByDate(LocalDate date);

	@Modifying
	@Query("delete from DailyStat s where s.date = :date")
	void deleteDay(@Param("date") LocalDate date);
}
