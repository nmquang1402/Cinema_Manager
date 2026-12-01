package com.cinema.management.user;

import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class RoleBootstrap implements ApplicationRunner {

	private final RoleRepository roleRepository;
	private final UserRepository userRepository;

	public RoleBootstrap(RoleRepository roleRepository, UserRepository userRepository) {
		this.roleRepository = roleRepository;
		this.userRepository = userRepository;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments arguments) {
		AppRole customer = ensureRole("CUSTOMER", "Khách hàng");
		ensureRole("STAFF", "Nhân viên");
		ensureRole("ADMIN", "Quản trị viên");

		List<AppUser> usersWithoutRoles = userRepository.findAllByRolesIsEmpty();
		for (AppUser user : usersWithoutRoles) {
			user.addRole(customer);
		}
		userRepository.saveAll(usersWithoutRoles);
	}

	private AppRole ensureRole(String code, String name) {
		return roleRepository.findByRoleCode(code)
				.orElseGet(() -> roleRepository.save(new AppRole(code, name)));
	}
}
