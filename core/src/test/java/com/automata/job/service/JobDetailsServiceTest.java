package com.automata.job.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.automata.job.domain.model.HttpJob;
import com.automata.job.domain.model.NarrowHttpJob;
import com.automata.job.domain.model.embedded.HttpJobGenericDetails;
import com.automata.job.domain.model.embedded.TargetSelector;
import com.automata.job.domain.model.enums.HttpJobScope;
import com.automata.job.domain.model.enums.SelectorType;
import com.automata.job.domain.valueobject.JobDetailsFileContainer;
import com.automata.job.domain.valueobject.WorkerAuth;
import com.automata.job.domain.valueobject.WorkerWordlist;
import com.automata.job.repository.HttpJobRepository;
import com.automata.routine.Routine;
import com.automata.routine.RoutineRepository;
import com.automata.tenant.AuthNameValuePair;
import com.automata.tenant.Tenant;
import com.automata.tenant.TenantSession;
import com.automata.wordlist.Wordlist;

@ExtendWith(MockitoExtension.class)
class JobDetailsServiceTest {

	@Mock
	HttpJobRepository httpJobRepo;
	@Mock
	RoutineRepository routineRepo;

	@InjectMocks
	JobDetailsService service;

	private Wordlist wordlist(long id, String name, String sha, long size) {
		Wordlist wordlist = new Wordlist();
		wordlist.setId(id);
		wordlist.setName(name);
		wordlist.setSha256(sha);
		wordlist.setSizeBytes(size);
		return wordlist;
	}

	private HttpJob job() {
		Routine routine = new Routine();
		routine.setId(2L);
		routine.setKey("fuzz");

		HttpJobGenericDetails details = HttpJobGenericDetails.builder().httpJobScope(HttpJobScope.NARROW)
				.targetSelector(new TargetSelector(SelectorType.SINGLE_REQUEST, null)).rate(5).build();

		NarrowHttpJob job = new NarrowHttpJob();
		job.setId(42L);
		job.setRoutine(routine);
		job.setGenericDetails(details);

		when(routineRepo.findById(2L)).thenReturn(Optional.of(routine));
		return job;
	}

	@Test
	void wordlistsOfTheJobAreGivenWithTheirHashSizeAndNameInTheOrderOfTheRepository() {
		HttpJob job = job();
		when(httpJobRepo.findWordlistsByJobId(42L)).thenReturn(List.of(wordlist(3L, "b", "bb", 20L), wordlist(9L, null, "cc", 5L)));

		JobDetailsFileContainer container = service.createJobDetailsContainer(job);

		assertEquals(List.of(new WorkerWordlist(3L, "b", "bb", 20L), new WorkerWordlist(9L, null, "cc", 5L)),
				container.wordlists());
	}

	@Test
	void jobWithoutWordlistsHasAnEmptyList() {
		HttpJob job = job();
		when(httpJobRepo.findWordlistsByJobId(42L)).thenReturn(List.of());

		assertEquals(List.of(), service.createJobDetailsContainer(job).wordlists());
	}

	private NarrowHttpJob jobOfTenant(Tenant tenant) {
		NarrowHttpJob job = (NarrowHttpJob) job();
		job.setTenant(tenant);
		when(httpJobRepo.findWordlistsByJobId(42L)).thenReturn(List.of());
		return job;
	}

	@Test
	void theSessionOfTheTenantBecomesTheNestedAuthOfTheContract() {
		TenantSession session = TenantSession.builder().headers(List.of(new AuthNameValuePair("Authorization", "Bearer a")))
				.cookies(List.of(new AuthNameValuePair("session", "abc")))
				.lifeTimeInSeconds(Instant.parse("2026-10-20T10:00:00Z")).populatedAt(Instant.parse("2026-10-20T09:00:00Z")).build();
		Tenant tenant = Tenant.builder().id(3L).session(session).build();

		WorkerAuth auth = service.createJobDetailsContainer(jobOfTenant(tenant)).auth();

		assertEquals(List.of("Authorization"), auth.data().headers().stream().map(AuthNameValuePair::getKey).toList());
		assertEquals(List.of("session"), auth.data().cookies().stream().map(AuthNameValuePair::getKey).toList());
		assertEquals(List.of(), auth.data().queryParameters());
		assertEquals(Instant.parse("2026-10-20T10:00:00Z"), auth.lifeTimeInSeconds());
		assertEquals(Instant.parse("2026-10-20T09:00:00Z"), auth.populatedAt());
	}

	@Test
	void aTenantWithoutASessionGivesNullAuthEvenWithCredentials() {
		Tenant tenant = Tenant.builder().id(3L).credentials(new com.automata.tenant.TenantCredentials("p", "s")).build();

		assertNull(service.createJobDetailsContainer(jobOfTenant(tenant)).auth());
	}

	@Test
	void aJobWithoutATenantGivesNullAuth() {
		assertNull(service.createJobDetailsContainer(jobOfTenant(null)).auth());
	}

	@Test
	void workerWordlistTakesTheFileFactsOfTheWordlist() {
		assertEquals(new WorkerWordlist(3L, "b", "bb", 20L), WorkerWordlist.of(wordlist(3L, "b", "bb", 20L)));
	}

}
