package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.SalesHistoryDay;

@Repository
public interface SalesHistoryRepository extends JpaRepository<SalesHistoryDay, LocalDate> {

	List<SalesHistoryDay> findTop10ByOrderByTotalDescDateDesc();

	/** Every day on record, best first (a few thousand rows at most). */
	List<SalesHistoryDay> findAllByOrderByTotalDescDateDesc();

	List<SalesHistoryDay> findByDateBetween(LocalDate from, LocalDate to);

	Optional<SalesHistoryDay> findFirstByOrderByDateAsc();
}
