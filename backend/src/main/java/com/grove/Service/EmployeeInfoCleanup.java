package com.grove.Service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.grove.Domain.EmployeeInfo;
import com.grove.Repository.EmployeeInfoRepository;

/**
 * Erases, for good, answers to the questions the owner took off the employee information form and asked
 * to have deleted. Only these named answers go; everything else is left exactly as it was. Runs at each
 * start and finds nothing after the first time.
 */
@Component
public class EmployeeInfoCleanup {

	private static final Logger log = LoggerFactory.getLogger(EmployeeInfoCleanup.class);
	private static final List<String> PERSONAL = List.of("address", "county", "gender", "citizenship", "cosmetologyLicense");
	private static final List<String> EMERGENCY = List.of("address");

	private final EmployeeInfoRepository infos;
	private final ObjectMapper json = new ObjectMapper();

	public EmployeeInfoCleanup(EmployeeInfoRepository infos) {
		this.infos = infos;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void eraseRemovedAnswers() {
		int people = 0;
		for (EmployeeInfo i : infos.findAll()) {
			try {
				String personal = without(i.getPersonal(), PERSONAL);
				String emergency = without(i.getEmergency(), EMERGENCY);
				if (personal == null && emergency == null) continue;
				if (personal != null) i.setPersonal(personal);
				if (emergency != null) i.setEmergency(emergency);
				infos.save(i);
				people++;
			} catch (JsonProcessingException | RuntimeException e) {
				// No details: the message could quote someone's answers.
				log.warn("Couldn't erase removed answers for user {} ({})", i.getUserId(), e.getClass().getSimpleName());
			}
		}
		if (people > 0) log.info("Erased answers to removed questions for {} people", people);
	}

	/** The section without these answers, or null when it has none of them. */
	private String without(String section, List<String> names) throws JsonProcessingException {
		if (section == null || section.isBlank()) return null;
		if (!(json.readTree(section) instanceof ObjectNode answers)) return null;
		int before = answers.size();
		answers.remove(names);
		return answers.size() == before ? null : json.writeValueAsString(answers);
	}
}
