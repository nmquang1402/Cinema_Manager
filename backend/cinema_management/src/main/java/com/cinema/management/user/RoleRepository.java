package com.cinema.management.user;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<AppRole, Long> {
	Optional<AppRole> findByRoleCode(String roleCode);
}
