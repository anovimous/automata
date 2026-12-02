package com.automata.job.api.dto;

import java.time.Instant;

import org.springframework.lang.Nullable;

import com.automata.job.domain.model.enums.HttpJobScope;
import com.automata.job.domain.model.enums.JobCreator;
import com.automata.job.domain.model.enums.JobState;

import lombok.Builder;

@Builder
public record HttpJobSummaryResponseDto(Long id, Instant creationDate, HttpJobScope scope, JobState currentState,
		Integer priority, Integer rate, Long routineId, String routineKey, JobCreator createdBy, boolean approved,
		boolean terminal, boolean waitingForAction, @Nullable Long hypothesisId) {

}
