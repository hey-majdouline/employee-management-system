package com.ems.organization;

import com.ems.audit.AuditService;
import com.ems.common.exception.ApiException;
import com.ems.organization.OrganizationDtos.DepartmentRequest;
import com.ems.organization.OrganizationDtos.DepartmentResponse;
import com.ems.organization.OrganizationDtos.HolidayRequest;
import com.ems.organization.OrganizationDtos.HolidayResponse;
import com.ems.organization.OrganizationDtos.PositionRequest;
import com.ems.organization.OrganizationDtos.PositionResponse;
import com.ems.organization.entity.Department;
import com.ems.organization.entity.Position;
import com.ems.organization.entity.PublicHoliday;
import com.ems.organization.repository.DepartmentRepository;
import com.ems.organization.repository.PositionRepository;
import com.ems.organization.repository.PublicHolidayRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Service
public class OrganizationService {

    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;
    private final PublicHolidayRepository holidayRepository;
    private final AuditService auditService;

    public OrganizationService(DepartmentRepository departmentRepository, PositionRepository positionRepository,
                               PublicHolidayRepository holidayRepository, AuditService auditService) {
        this.departmentRepository = departmentRepository;
        this.positionRepository = positionRepository;
        this.holidayRepository = holidayRepository;
        this.auditService = auditService;
    }

    // ------------------------- Départements -------------------------

    @Transactional(readOnly = true)
    public List<DepartmentResponse> listDepartments(boolean activeOnly) {
        List<Department> departments = activeOnly ? departmentRepository.findByActiveTrueOrderByNameAsc()
                : departmentRepository.findAllByOrderByNameAsc();
        return departments.stream().map(OrganizationService::toDto).toList();
    }

    @Transactional
    public DepartmentResponse createDepartment(DepartmentRequest request) {
        if (departmentRepository.existsByCodeIgnoreCase(request.code().trim())) {
            throw ApiException.conflict("Un département existe déjà avec ce code");
        }
        if (departmentRepository.existsByNameIgnoreCase(request.name().trim())) {
            throw ApiException.conflict("Un département existe déjà avec ce nom");
        }
        Department department = new Department();
        apply(department, request);
        departmentRepository.save(department);
        auditService.log("DEPARTMENT_CREATED", "Department", department.getId(), null, toAuditMap(department));
        return toDto(department);
    }

    @Transactional
    public DepartmentResponse updateDepartment(Long id, DepartmentRequest request) {
        Department department = departmentRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Département introuvable"));
        Map<String, Object> old = toAuditMap(department);
        if (!department.getCode().equalsIgnoreCase(request.code().trim()) && departmentRepository.existsByCodeIgnoreCase(request.code().trim())) {
            throw ApiException.conflict("Un département existe déjà avec ce code");
        }
        if (!department.getName().equalsIgnoreCase(request.name().trim()) && departmentRepository.existsByNameIgnoreCase(request.name().trim())) {
            throw ApiException.conflict("Un département existe déjà avec ce nom");
        }
        apply(department, request);
        departmentRepository.save(department);
        auditService.log("DEPARTMENT_UPDATED", "Department", department.getId(), old, toAuditMap(department));
        return toDto(department);
    }

    private void apply(Department department, DepartmentRequest request) {
        department.setCode(request.code().trim().toUpperCase());
        department.setName(request.name().trim());
        department.setDescription(trimToNull(request.description()));
        department.setActive(request.active() == null || request.active());
    }

    private static Map<String, Object> toAuditMap(Department d) {
        return Map.of("code", d.getCode(), "name", d.getName(), "active", d.isActive());
    }

    private static DepartmentResponse toDto(Department d) {
        return new DepartmentResponse(d.getId(), d.getCode(), d.getName(), d.getDescription(), d.isActive());
    }

    // ------------------------- Postes -------------------------

    @Transactional(readOnly = true)
    public List<PositionResponse> listPositions(boolean activeOnly) {
        List<Position> positions = activeOnly ? positionRepository.findByActiveTrueOrderByTitleAsc()
                : positionRepository.findAllByOrderByTitleAsc();
        return positions.stream().map(OrganizationService::toDto).toList();
    }

    @Transactional
    public PositionResponse createPosition(PositionRequest request) {
        if (positionRepository.existsByCodeIgnoreCase(request.code().trim())) {
            throw ApiException.conflict("Un poste existe déjà avec ce code");
        }
        if (positionRepository.existsByTitleIgnoreCase(request.title().trim())) {
            throw ApiException.conflict("Un poste existe déjà avec cet intitulé");
        }
        Position position = new Position();
        apply(position, request);
        positionRepository.save(position);
        auditService.log("POSITION_CREATED", "Position", position.getId(), null, toAuditMap(position));
        return toDto(position);
    }

    @Transactional
    public PositionResponse updatePosition(Long id, PositionRequest request) {
        Position position = positionRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Poste introuvable"));
        Map<String, Object> old = toAuditMap(position);
        if (!position.getCode().equalsIgnoreCase(request.code().trim()) && positionRepository.existsByCodeIgnoreCase(request.code().trim())) {
            throw ApiException.conflict("Un poste existe déjà avec ce code");
        }
        if (!position.getTitle().equalsIgnoreCase(request.title().trim()) && positionRepository.existsByTitleIgnoreCase(request.title().trim())) {
            throw ApiException.conflict("Un poste existe déjà avec cet intitulé");
        }
        apply(position, request);
        positionRepository.save(position);
        auditService.log("POSITION_UPDATED", "Position", position.getId(), old, toAuditMap(position));
        return toDto(position);
    }

    private void apply(Position position, PositionRequest request) {
        position.setCode(request.code().trim().toUpperCase());
        position.setTitle(request.title().trim());
        position.setDescription(trimToNull(request.description()));
        position.setActive(request.active() == null || request.active());
    }

    private static Map<String, Object> toAuditMap(Position p) {
        return Map.of("code", p.getCode(), "title", p.getTitle(), "active", p.isActive());
    }

    private static PositionResponse toDto(Position p) {
        return new PositionResponse(p.getId(), p.getCode(), p.getTitle(), p.getDescription(), p.isActive());
    }

    // ------------------------- Jours fériés -------------------------

    @Transactional(readOnly = true)
    public List<HolidayResponse> listHolidays(Integer year) {
        List<PublicHoliday> holidays;
        if (year != null) {
            holidays = holidayRepository.findByHolidayDateBetweenOrderByHolidayDateAsc(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        } else {
            holidays = holidayRepository.findAllByOrderByHolidayDateAsc();
        }
        return holidays.stream().map(OrganizationService::toDto).toList();
    }

    @Transactional
    public HolidayResponse createHoliday(HolidayRequest request) {
        if (holidayRepository.existsByHolidayDate(request.date())) {
            throw ApiException.conflict("Un jour férié existe déjà à cette date");
        }
        PublicHoliday holiday = new PublicHoliday();
        holiday.setHolidayDate(request.date());
        holiday.setName(request.name().trim());
        holidayRepository.save(holiday);
        auditService.log("HOLIDAY_CREATED", "PublicHoliday", holiday.getId(), null,
                Map.of("date", holiday.getHolidayDate().toString(), "name", holiday.getName()));
        return toDto(holiday);
    }

    @Transactional
    public void deleteHoliday(Long id) {
        PublicHoliday holiday = holidayRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Jour férié introuvable"));
        holidayRepository.delete(holiday);
        auditService.log("HOLIDAY_DELETED", "PublicHoliday", id, toDto(holiday), null);
    }

    private static HolidayResponse toDto(PublicHoliday h) {
        return new HolidayResponse(h.getId(), h.getHolidayDate(), h.getName());
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
