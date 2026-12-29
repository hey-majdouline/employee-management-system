package com.ems.user;

import com.ems.audit.AuditService;
import com.ems.common.PageResponse;
import com.ems.common.exception.ApiException;
import com.ems.employee.TeamAccessService;
import com.ems.employee.entity.Employee;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.leave.entity.LeaveStatus;
import com.ems.leave.repository.LeaveRequestRepository;
import com.ems.security.CurrentUser;
import com.ems.security.PasswordGenerator;
import com.ems.security.RefreshTokenService;
import com.ems.user.dto.UserDtos.CreateUserRequest;
import com.ems.user.dto.UserDtos.CreatedUserResponse;
import com.ems.user.dto.UserDtos.ResetPasswordResponse;
import com.ems.user.dto.UserDtos.UpdateStatusRequest;
import com.ems.user.dto.UserDtos.UpdateUserRequest;
import com.ems.user.dto.UserDtos.UserResponse;
import com.ems.user.entity.Role;
import com.ems.user.entity.User;
import com.ems.user.repository.RoleRepository;
import com.ems.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final AuditService auditService;
    private final EmployeeRepository employeeRepository;
    private final TeamAccessService teamAccessService;
    private final LeaveRequestRepository leaveRequestRepository;

    public UserService(UserRepository userRepository, RoleRepository roleRepository, PasswordEncoder passwordEncoder,
                       RefreshTokenService refreshTokenService, AuditService auditService,
                       EmployeeRepository employeeRepository, TeamAccessService teamAccessService,
                       LeaveRequestRepository leaveRequestRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.auditService = auditService;
        this.employeeRepository = employeeRepository;
        this.teamAccessService = teamAccessService;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    /**
     * Un manager qui encadre encore une équipe active (ou qui a des demandes de congé en attente
     * de sa décision) ne peut ni perdre son rôle MANAGER ni être désactivé.
     */
    private void guardManagerWithTeam(User user, String action) {
        Employee employee = employeeRepository.findByUserId(user.getId()).orElse(null);
        if (employee == null) {
            return;
        }
        List<Long> team = teamAccessService.activeTeamIds(employee.getId());
        if (!team.isEmpty()) {
            throw ApiException.conflict(action + " : " + team.size()
                    + " membre(s) actif(s) sont rattachés à son équipe. Réaffectez-les d'abord.");
        }
        long pending = leaveRequestRepository.countByManagerIdAndStatus(employee.getId(), LeaveStatus.PENDING_MANAGER);
        if (pending > 0) {
            throw ApiException.conflict(action + " : " + pending + " demande(s) de congé attendent encore sa validation.");
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(String search, String roleCode, int page, int size) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("email")), "%" + search.trim().toLowerCase() + "%"));
            }
            if (roleCode != null && !roleCode.isBlank()) {
                predicates.add(cb.equal(root.get("role").get("code"), roleCode));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Page<User> result = userRepository.findAll(spec, PageRequest.of(page, size, Sort.by("id").ascending()));
        return PageResponse.of(result, AuthService::toResponse);
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return AuthService.toResponse(find(id));
    }

    @Transactional
    public CreatedUserResponse create(CreateUserRequest request) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("Un compte existe déjà avec cet e-mail");
        }
        Role role = roleRepository.findByCode(request.roleCode())
                .orElseThrow(() -> ApiException.badRequest("Rôle inconnu : " + request.roleCode()));
        String tempPassword = PasswordGenerator.generate();
        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        user.setPasswordHash(passwordEncoder.encode(tempPassword));
        user.setEnabled(true);
        user.setMustChangePassword(true);
        userRepository.save(user);
        auditService.log("USER_CREATED", "User", user.getId(), null,
                Map.of("email", user.getEmail(), "role", role.getCode()));
        return new CreatedUserResponse(AuthService.toResponse(user), tempPassword,
                "Compte créé. Communiquez le mot de passe temporaire à l'utilisateur : il devra le changer à la première connexion.");
    }

    @Transactional
    public UserResponse update(Long id, UpdateUserRequest request) {
        User user = find(id);
        Map<String, Object> old = Map.of("email", user.getEmail(), "role", user.getRole().getCode());
        if (request.email() != null && !request.email().isBlank()) {
            String email = request.email().trim().toLowerCase();
            if (!email.equals(user.getEmail()) && userRepository.existsByEmailIgnoreCase(email)) {
                throw ApiException.conflict("Un compte existe déjà avec cet e-mail");
            }
            user.setEmail(email);
        }
        if (request.roleCode() != null && !request.roleCode().isBlank() && !request.roleCode().equals(user.getRole().getCode())) {
            Role newRole = roleRepository.findByCode(request.roleCode())
                    .orElseThrow(() -> ApiException.badRequest("Rôle inconnu : " + request.roleCode()));
            if ("ADMIN".equals(user.getRole().getCode()) && userRepository.countByRole_Code("ADMIN") <= 1) {
                throw ApiException.conflict("Impossible de retirer le rôle du dernier administrateur");
            }
            if (user.getId().equals(CurrentUser.get().id())) {
                throw ApiException.badRequest("Vous ne pouvez pas modifier votre propre rôle");
            }
            if (!"MANAGER".equals(newRole.getCode())) {
                guardManagerWithTeam(user, "Impossible de changer le rôle de ce manager");
            }
            user.setRole(newRole);
        }
        userRepository.save(user);
        auditService.log("USER_UPDATED", "User", user.getId(), old,
                Map.of("email", user.getEmail(), "role", user.getRole().getCode()));
        return AuthService.toResponse(user);
    }

    @Transactional
    public UserResponse updateStatus(Long id, UpdateStatusRequest request) {
        User user = find(id);
        boolean enabled = Boolean.TRUE.equals(request.enabled());
        if (!enabled) {
            if (user.getId().equals(CurrentUser.get().id())) {
                throw ApiException.badRequest("Vous ne pouvez pas désactiver votre propre compte");
            }
            if ("ADMIN".equals(user.getRole().getCode()) && userRepository.countByRole_Code("ADMIN") <= 1) {
                throw ApiException.conflict("Impossible de désactiver le dernier administrateur");
            }
            guardManagerWithTeam(user, "Impossible de désactiver ce manager");
        }
        boolean old = user.isEnabled();
        user.setEnabled(enabled);
        if (!enabled) {
            user.setLockedUntil(null);
        }
        userRepository.save(user);
        if (!enabled) {
            refreshTokenService.revokeAllForUser(user.getId());
        }
        auditService.log(enabled ? "USER_ENABLED" : "USER_DISABLED", "User", user.getId(),
                Map.of("enabled", old), Map.of("enabled", enabled));
        return AuthService.toResponse(user);
    }

    @Transactional
    public ResetPasswordResponse resetPassword(Long id) {
        User user = find(id);
        String tempPassword = PasswordGenerator.generate();
        user.setPasswordHash(passwordEncoder.encode(tempPassword));
        user.setMustChangePassword(true);
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user.getId());
        auditService.log("USER_PASSWORD_RESET", "User", user.getId(), null, Map.of("email", user.getEmail()));
        return new ResetPasswordResponse(user.getId(), tempPassword,
                "Mot de passe réinitialisé. L'utilisateur devra le changer à sa prochaine connexion.");
    }

    private User find(Long id) {
        return userRepository.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable"));
    }
}
