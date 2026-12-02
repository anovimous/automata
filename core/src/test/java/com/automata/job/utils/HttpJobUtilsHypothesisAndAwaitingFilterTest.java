package com.automata.job.utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

import com.automata.job.api.dto.HttpJobFilter;
import com.automata.job.domain.model.HttpJob;
import com.automata.job.domain.model.enums.JobCreator;
import com.automata.job.domain.model.enums.JobState;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;

@SuppressWarnings({ "unchecked", "rawtypes" })
class HttpJobUtilsHypothesisAndAwaitingFilterTest {

	private final Root<HttpJob> root = mock(Root.class);
	private final CriteriaQuery<?> query = mock(CriteriaQuery.class);
	private final CriteriaBuilder cb = mock(CriteriaBuilder.class);
	private final Path hypothesisPath = mock(Path.class);
	private final Path hypothesisIdPath = mock(Path.class);
	private final Path createdByPath = mock(Path.class);
	private final Path genericDetailsPath = mock(Path.class);
	private final Path currentStatePath = mock(Path.class);
	private final Path aiResultPath = mock(Path.class);

	private HttpJobFilter filter(Long hostId, Long hypothesisId, Boolean awaiting) {
		return new HttpJobFilter(null, hostId, null, null, Set.of(), null, null, null, hypothesisId, awaiting);
	}

	private void wirePaths() {
		when(root.get("hypothesis")).thenReturn(hypothesisPath);
		when(hypothesisPath.get("id")).thenReturn(hypothesisIdPath);
		when(root.get("createdBy")).thenReturn(createdByPath);
		when(root.get("genericDetails")).thenReturn(genericDetailsPath);
		when(genericDetailsPath.get("currentState")).thenReturn(currentStatePath);
		when(root.get("aiResult")).thenReturn(aiResultPath);
	}

	// The host filter reads the host of the narrow job through a treated root
	private void wireHostPath() {
		Root narrowRoot = mock(Root.class);
		Path hostPath = mock(Path.class);
		when(cb.treat(any(Root.class), any(Class.class))).thenReturn(narrowRoot);
		when(narrowRoot.get("host")).thenReturn(hostPath);
		when(hostPath.get("id")).thenReturn(mock(Path.class));
	}

	private void apply(HttpJobFilter filter) {
		Specification<HttpJob> spec = HttpJobUtils.buildSpecification(filter);
		spec.toPredicate(root, query, cb);
	}

	@Test
	void theHypothesisIsComparedById() {
		wirePaths();

		apply(filter(null, 12L, null));

		verify(cb).equal(hypothesisIdPath, 12L);
	}

	@Test
	void theHypothesisIsComparedByIdAlsoWithAHostFilter() {
		wirePaths();
		wireHostPath();

		apply(filter(3L, 12L, null));

		verify(cb).equal(hypothesisIdPath, 12L);
	}

	@Test
	void awaitingAiResultSelectsTerminalAiJobsWithoutAResult() {
		wirePaths();

		apply(filter(null, null, true));

		verify(cb).equal(createdByPath, JobCreator.AI);
		verify(currentStatePath).in(JobState.terminalStates());
		verify(cb).isNull(aiResultPath);
	}

	@Test
	void awaitingAiResultAlsoWorksWithAHostFilter() {
		wirePaths();
		wireHostPath();

		apply(filter(3L, null, true));

		verify(cb).equal(createdByPath, JobCreator.AI);
		verify(cb).isNull(aiResultPath);
	}

	@Test
	void awaitingAiResultFalseAndNullAddNothing() {
		apply(filter(null, null, false));
		apply(filter(null, null, null));

		verify(cb, never()).isNull(any());
		verify(cb, never()).equal(any(), any(Object.class));
	}

	@Test
	void withoutAHypothesisNothingIsFilteredOnIt() {
		apply(filter(null, null, null));

		verify(root, never()).get("hypothesis");
	}

}
