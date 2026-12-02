package com.automata.loginguide;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// The login guide of a host: only a person writes it
@RestController
@RequestMapping("/api/hosts/{hostId}/login-guide")
@RequiredArgsConstructor
public class LoginGuideController {

	private final LoginGuideService guideService;

	@GetMapping("")
	public ResponseEntity<LoginGuideResponse> getLoginGuide(@PathVariable Long hostId) {

		return ResponseEntity.ok(LoginGuideMapper.toResponse(guideService.get(hostId)));

	}

	@PutMapping("")
	public ResponseEntity<Void> putLoginGuide(@PathVariable Long hostId, @Valid @RequestBody LoginGuideRequest request) {

		guideService.put(hostId, request);

		return ResponseEntity.status(204).build();

	}

	@DeleteMapping("")
	public ResponseEntity<Void> deleteLoginGuide(@PathVariable Long hostId) {

		guideService.delete(hostId);

		return ResponseEntity.status(204).build();

	}

}
