package com.automata.loginguide;

import jakarta.validation.constraints.NotBlank;

public record LoginGuideRequest(@NotBlank String loginUrl, @NotBlank String loginInstructions,
		@NotBlank String sessionCheckUrl) {

}
