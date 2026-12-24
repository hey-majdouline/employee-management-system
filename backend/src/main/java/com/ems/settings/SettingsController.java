package com.ems.settings;

import com.ems.settings.SettingsDtos.SettingResponse;
import com.ems.settings.SettingsDtos.UpdateSettingsRequest;
import com.ems.settings.entity.AppSetting;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/settings")
public class SettingsController {

    private final SettingsService settingsService;

    public SettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public List<SettingResponse> list() {
        return settingsService.listAll().stream().map(SettingsController::toDto).toList();
    }

    @PutMapping
    @PreAuthorize("hasAuthority('PERM_setting:manage')")
    public List<SettingResponse> update(@Valid @RequestBody UpdateSettingsRequest request) {
        return request.settings().stream()
                .map(s -> settingsService.update(s.key(), s.value()))
                .map(SettingsController::toDto)
                .toList();
    }

    private static SettingResponse toDto(AppSetting s) {
        return new SettingResponse(s.getSettingKey(), s.getSettingValue(), s.getValueType(), s.getDescription());
    }
}
