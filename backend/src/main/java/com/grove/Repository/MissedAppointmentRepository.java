package com.grove.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.grove.Domain.MissedAppointment;

@Repository
public interface MissedAppointmentRepository extends JpaRepository<MissedAppointment, Long> {

	List<MissedAppointment> findByApptDateBetween(LocalDate from, LocalDate to);

	List<MissedAppointment> findByClientIdInAndApptDateBetween(Collection<Long> clientIds, LocalDate from, LocalDate to);

	@Modifying
	@Transactional
	@Query("delete from MissedAppointment m where m.kind = :kind"
		+ " and m.apptDate between :from and :to")
	void deleteNoShows(@Param("kind") MissedAppointment.Kind kind, @Param("from") LocalDate from, @Param("to") LocalDate to);

	@Modifying
	@Transactional
	@Query("delete from MissedAppointment m where m.kind = :kind"
		+ " and m.cancelledAt >= :from and m.cancelledAt < :to")
	void deleteLateCancels(@Param("kind") MissedAppointment.Kind kind, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

	@Modifying
	@Transactional
	@Query("delete from MissedAppointment m where m.apptDate < :before")
	void deleteOlderThan(@Param("before") LocalDate before);
}
