package com.automata.loginguide;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LoginGuideRepository extends JpaRepository<LoginGuide, Long> {

	Optional<LoginGuide> findByHostId(Long hostId);

}
