package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.MarketingItem;

@Repository
public interface MarketingItemRepository extends JpaRepository<MarketingItem, Long> {

	/** Ads running at any point between two days: started by the last day and not expired before the first. */
	List<MarketingItem> findByStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateAscIdAsc(LocalDate to, LocalDate from);
}
