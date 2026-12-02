package com.automata.job.api.dto;

import java.time.Instant;

import org.springframework.lang.Nullable;

import com.automata.job.domain.model.enums.HttpJobScope;
import com.automata.job.domain.model.enums.JobOrigin;
import com.automata.job.domain.model.enums.JobState;

import lombok.Builder;

@Builder
public record RequestJobSummaryResponseDto(Long id, Instant creationDate, HttpJobScope scope, JobState currentState,
		Integer priority, Integer rate, String routineKey, boolean approved, boolean terminal, boolean waitingForAction, JobOrigin origin,
		@Nullable Long hypothesisId) {

}
