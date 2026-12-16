package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.KioskDay;

@Repository
public interface KioskDayRepository extends JpaRepository<KioskDay, LocalDate> {

	List<KioskDay> findByDateBetweenOrderByDateAsc(LocalDate from, LocalDate to);
}
