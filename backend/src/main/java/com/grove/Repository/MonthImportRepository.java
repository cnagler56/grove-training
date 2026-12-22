package com.grove.Repository;

import java.time.LocalDate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.MonthImport;

@Repository
public interface MonthImportRepository extends JpaRepository<MonthImport, LocalDate> {
}
