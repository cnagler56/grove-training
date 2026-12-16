package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.grove.Domain.KioskStylistDay;

@Repository
public interface KioskStylistDayRepository extends JpaRepository<KioskStylistDay, Long> {

	List<KioskStylistDay> findByDateBetween(LocalDate from, LocalDate to);

	@Transactional
	void deleteByDate(LocalDate date);
}
