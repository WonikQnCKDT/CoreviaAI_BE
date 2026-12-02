package org.wonik.global.user.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.global.common.type.AdditionalRole;
import org.wonik.global.user.entity.UserAdditionalRoleAssignment;

public interface UserAdditionalRoleRepository extends JpaRepository<UserAdditionalRoleAssignment, Long> {

	List<UserAdditionalRoleAssignment> findAllByUserIdOrderByRole(Long userId);

	List<UserAdditionalRoleAssignment> findAllByUserIdIn(Collection<Long> userIds);

	boolean existsByUserIdAndRole(Long userId, AdditionalRole role);
}
