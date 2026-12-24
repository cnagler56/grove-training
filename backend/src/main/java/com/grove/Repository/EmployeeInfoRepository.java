package com.grove.Repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.grove.Domain.EmployeeInfo;

@Repository
public interface EmployeeInfoRepository extends JpaRepository<EmployeeInfo, Long> {

	Optional<EmployeeInfo> findByInviteHash(String inviteHash);

	@Modifying
	@Query("delete from EmployeeInfo e where e.userId = :userId")
	void deleteByUserId(@Param("userId") Long userId);
}
