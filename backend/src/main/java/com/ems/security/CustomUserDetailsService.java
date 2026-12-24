package com.ems.security;

import com.ems.employee.repository.EmployeeRepository;
import com.ems.user.entity.User;
import com.ems.user.repository.RoleRepository;
import com.ems.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Charge un utilisateur par e-mail avec son rôle, ses permissions et son éventuel profil employé.
 */
@Service
public class CustomUserDetailsService {

    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final RoleRepository roleRepository;

    public CustomUserDetailsService(UserRepository userRepository, EmployeeRepository employeeRepository, RoleRepository roleRepository) {
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.roleRepository = roleRepository;
    }

    @Transactional(readOnly = true)
    public UserPrincipal loadByEmail(String email) {
        User user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> com.ems.common.exception.ApiException.unauthorized("Identifiants invalides"));
        // force le chargement du rôle et des permissions dans la transaction
        user.getRole().getPermissions().size();
        Long employeeId = employeeRepository.findByUserId(user.getId()).map(e -> e.getId()).orElse(null);
        return new UserPrincipal(user, employeeId);
    }

    @Transactional(readOnly = true)
    public UserPrincipal loadById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> com.ems.common.exception.ApiException.unauthorized("Utilisateur introuvable"));
        user.getRole().getPermissions().size();
        Long employeeId = employeeRepository.findByUserId(user.getId()).map(e -> e.getId()).orElse(null);
        return new UserPrincipal(user, employeeId);
    }

    @Transactional(readOnly = true)
    public Long roleId(String roleCode) {
        return roleRepository.findByCode(roleCode)
                .orElseThrow(() -> com.ems.common.exception.ApiException.notFound("Rôle introuvable : " + roleCode)).getId();
    }
}
