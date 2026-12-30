package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.ScheduleSignOff;

@Repository
public interface ScheduleSignOffRepository extends JpaRepository<ScheduleSignOff, Long> {

	List<ScheduleSignOff> findByWeekStart(LocalDate weekStart);
}
