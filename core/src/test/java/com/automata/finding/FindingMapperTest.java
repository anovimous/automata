package com.automata.finding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.automata.finding.common.dto.FindingDetailedResponse;
import com.automata.finding.common.dto.FindingSummaryResponse;
import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;
import com.automata.host.Host;
import com.automata.hypothesis.Hypothesis;
import com.automata.job.domain.model.NarrowHttpJob;
import com.automata.request.Request;
import com.automata.vulnerability.Vulnerability;

class FindingMapperTest {

	private static Finding.FindingBuilder base() {
		Vulnerability vuln = new Vulnerability();
		vuln.setId(5L);
		return Finding.builder().id(1L).host(Host.of(1L)).vulnerability(vuln).severity(7.5).status(FindingStatus.CONFIRMED)
				.confidence(8.0).evidence("XSS found").impact("account takeover").reproductionSteps(List.of("Step 1"))
				.createdBy(FindingCreator.AI);
	}

	@Test
	void toDetailedResponseMapsAllFields() {
		Instant now = Instant.now();
		NarrowHttpJob job = new NarrowHttpJob();
		job.setId(3L);
		NarrowHttpJob otherJob = new NarrowHttpJob();
		otherJob.setId(2L);

		Finding finding = base().creationDate(now).requests(Set.of(Request.of(12L), Request.of(10L)))
				.jobs(Set.of(job, otherJob)).caidoRequestIds(List.of(77L, 78L))
				.hypothesis(Hypothesis.builder().id(6L).build()).severityVector("CVSS:4.0/AV:N")
				.preconditions(List.of("logged in")).finderReasoning("saw the id echoed").stateChanging(true)
				.aiDescription("desc").humanVerdict(HumanVerdict.TRUE_POSITIVE).humanComment("confirmed")
				.reviewedAt(now).build();

		FindingDetailedResponse response = FindingMapper.toDetailedResponse(finding);

		assertEquals(1L, response.id());
		assertEquals(now, response.creationDate());
		assertEquals(List.of(10L, 12L), response.requestIds());
		assertEquals(List.of(2L, 3L), response.jobIds());
		assertEquals(List.of(77L, 78L), response.caidoRequestIds());
		assertEquals(6L, response.hypothesisId());
		assertEquals(1L, response.hostId());
		assertEquals(5L, response.vulnerabilityId());
		assertEquals(7.5, response.severity());
		assertEquals("CVSS:4.0/AV:N", response.severityVector());
		assertEquals(FindingStatus.CONFIRMED, response.status());
		assertEquals(8.0, response.confidence());
		assertEquals("XSS found", response.evidence());
		assertEquals("account takeover", response.impact());
		assertEquals(List.of("logged in"), response.preconditions());
		assertEquals(List.of("Step 1"), response.reproductionSteps());
		assertEquals("saw the id echoed", response.finderReasoning());
		assertEquals(true, response.stateChanging());
		assertEquals(FindingCreator.AI, response.createdBy());
		assertEquals("desc", response.aiDescription());
		assertEquals(HumanVerdict.TRUE_POSITIVE, response.humanVerdict());
		assertEquals("confirmed", response.humanComment());
		assertEquals(now, response.reviewedAt());
	}

	@Test
	void aFindingWithoutRequestsJobsOrHypothesisHasEmptyListsAndNull() {
		FindingDetailedResponse response = FindingMapper.toDetailedResponse(base().build());

		assertEquals(List.of(), response.requestIds());
		assertEquals(List.of(), response.jobIds());
		assertNull(response.hypothesisId());
		assertNull(response.caidoRequestIds());
		assertNull(response.preconditions());
		assertEquals(false, response.stateChanging());
		assertNull(response.humanVerdict());
	}

	@Test
	void toSummaryResponseMapsTheListFields() {
		Instant now = Instant.now();
		Finding finding = base().creationDate(now).requests(Set.of(Request.of(10L))).hypothesis(Hypothesis.builder().id(6L).build())
				.humanVerdict(HumanVerdict.FALSE_POSITIVE).build();

		FindingSummaryResponse response = FindingMapper.toSummaryResponse(finding);

		assertEquals(1L, response.id());
		assertEquals(List.of(10L), response.requestIds());
		assertEquals(1L, response.hostId());
		assertEquals(6L, response.hypothesisId());
		assertEquals(5L, response.vulnerabilityId());
		assertEquals(7.5, response.severity());
		assertEquals(HumanVerdict.FALSE_POSITIVE, response.humanVerdict());
		assertEquals(now, response.creationDate());
	}

}
