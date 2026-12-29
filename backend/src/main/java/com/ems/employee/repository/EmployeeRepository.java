package com.ems.employee.repository;

import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long>, JpaSpecificationExecutor<Employee> {

    Optional<Employee> findByUserId(Long userId);

    List<Employee> findByStatusAndUserIdIn(EmployeeStatus status, Collection<Long> userIds);

    boolean existsByUserId(Long userId);

    List<Employee> findByManagerIdAndStatus(Long managerId, EmployeeStatus status);

    List<Employee> findByStatus(EmployeeStatus status);

    List<Employee> findByDepartmentId(Long departmentId);

    long countByStatus(EmployeeStatus status);

    long countByStatusAndManagerId(EmployeeStatus status, Long managerId);

    Optional<Employee> findFirstByOrderByIdDesc();

    boolean existsByEmployeeNumber(String employeeNumber);

    @Query("select e.id from Employee e where e.managerId = :managerId and e.status = 'ACTIVE'")
    List<Long> findActiveTeamIds(Long managerId);
}
