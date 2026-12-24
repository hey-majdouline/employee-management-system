package com.ems.employee;

import com.ems.common.exception.ApiException;
import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Point unique de contrôle du périmètre "équipe" : un manager ne voit que ses subordonnés directs actifs.
 * Toute tentative hors périmètre renvoie 403 (et non 404) pour ne pas divulguer l'existence de la ressource.
 */
@Service
public class TeamAccessService {

    private final EmployeeRepository employeeRepository;

    public TeamAccessService(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Transactional(readOnly = true)
    public Employee requireCurrentEmployee() {
        Long userId = CurrentUser.get().id();
        return employeeRepository.findByUserId(userId)
                .orElseThrow(() -> ApiException.forbidden("Aucun profil employé n'est associé à ce compte"));
    }

    @Transactional(readOnly = true)
    public Employee findEmployee(Long employeeId) {
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> ApiException.notFound("Employé introuvable"));
    }

    @Transactional(readOnly = true)
    public List<Long> activeTeamIds(Long managerEmployeeId) {
        return employeeRepository.findActiveTeamIds(managerEmployeeId);
    }

    /**
     * Vérifie que l'employé cible appartient bien à l'équipe (subordonné direct actif ou historique) du manager.
     */
    public void requireManagerOf(Employee manager, Employee target) {
        if (manager.getId().equals(target.getManagerId())) {
            return;
        }
        if (target.getManagerId() != null) {
            throw ApiException.forbidden("Cet employé n'appartient pas à votre équipe");
        }
        throw ApiException.forbidden("Cet employé n'appartient pas à votre équipe");
    }

    @Transactional(readOnly = true)
    public boolean isManagerOf(Long managerEmployeeId, Long targetEmployeeId) {
        Employee target = employeeRepository.findById(targetEmployeeId).orElse(null);
        return target != null && managerEmployeeId.equals(target.getManagerId()) && target.getStatus() == EmployeeStatus.ACTIVE;
    }
}
