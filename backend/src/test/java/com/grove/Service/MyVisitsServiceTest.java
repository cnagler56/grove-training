package com.grove.Service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The small pieces of reading an owner's visits. */
class MyVisitsServiceTest {

	@Test
	void averageDaysBetweenVisits() {
		assertThat(MyVisitsService.usualDays(List.of(LocalDate.of(2026, 1, 1)))).isNull();
		// Out of order and a repeated day still give the plain average.
		assertThat(MyVisitsService.usualDays(List.of(LocalDate.of(2026, 3, 2), LocalDate.of(2026, 1, 1),
			LocalDate.of(2026, 1, 31), LocalDate.of(2026, 1, 31)))).isEqualTo(30);
	}

	@Test
	void salonUltimatesBlankLastNameIsDropped() {
		assertThat(MyVisitsService.cleanName("House _")).isEqualTo("House");
		assertThat(MyVisitsService.cleanName("  Ava Stone ")).isEqualTo("Ava Stone");
		assertThat(MyVisitsService.cleanName(null)).isEmpty();
	}

	@Test
	void anUnexpectedHistoryShapeSaysSo() throws Exception {
		var service = new MyVisitsService(null, null, "America/Chicago");
		var view = service.build(new MyVisitsService.Match(1, "Test Client", null, null), "{\"response\":{}}", null,
			LocalDate.of(2026, 12, 2), java.time.Instant.now());
		assertThat(view.status()).isEqualTo(MyVisitsService.Status.FAILED);
		assertThat(view.problem()).isNotNull();
	}
}
