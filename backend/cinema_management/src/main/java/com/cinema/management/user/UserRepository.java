package com.cinema.management.user;

import java.util.Optional;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<AppUser, Long> {
	Optional<AppUser> findByEmail(String email);

	Optional<AppUser> findByPhone(String phone);

	boolean existsByEmail(String email);

	boolean existsByPhone(String phone);

	List<AppUser> findAllByRolesIsEmpty();
}
