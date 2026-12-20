package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.PayrollCost;

@Repository
public interface PayrollCostRepository extends JpaRepository<PayrollCost, LocalDate> {

	List<PayrollCost> findTop26ByOrderByCheckDateDesc();
}
