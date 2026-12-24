package com.ems.settings;

import com.ems.audit.AuditService;
import com.ems.common.exception.ApiException;
import com.ems.config.AppProperties;
import com.ems.security.CurrentUser;
import com.ems.settings.entity.AppSetting;
import com.ems.settings.repository.AppSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Accès typé aux paramètres de l'application (table app_settings + fuseau horaire de configuration).
 */
@Service
public class SettingsService {

    private final AppSettingRepository repository;
    private final AppProperties appProperties;
    private final AuditService auditService;

    public SettingsService(AppSettingRepository repository, AppProperties appProperties, AuditService auditService) {
        this.repository = repository;
        this.appProperties = appProperties;
        this.auditService = auditService;
    }

    public ZoneId zone() {
        return ZoneId.of(appProperties.timezone());
    }

    @Transactional(readOnly = true)
    public String get(String key, String defaultValue) {
        return repository.findById(key).map(AppSetting::getSettingValue).orElse(defaultValue);
    }

    @Transactional(readOnly = true)
    public String getRequired(String key) {
        return repository.findById(key).map(AppSetting::getSettingValue)
                .orElseThrow(() -> new IllegalStateException("Paramètre manquant : " + key));
    }

    @Transactional(readOnly = true)
    public int getInt(String key, int defaultValue) {
        try {
            return Integer.parseInt(get(key, String.valueOf(defaultValue)).trim());
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }

    @Transactional(readOnly = true)
    public BigDecimal getDecimal(String key, BigDecimal defaultValue) {
        try {
            return new BigDecimal(get(key, defaultValue.toPlainString()).trim());
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }

    @Transactional(readOnly = true)
    public boolean getBoolean(String key, boolean defaultValue) {
        return Boolean.parseBoolean(get(key, String.valueOf(defaultValue)).trim());
    }

    @Transactional(readOnly = true)
    public LocalTime getTime(String key, LocalTime defaultValue) {
        try {
            return LocalTime.parse(get(key, defaultValue.toString()).trim());
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    @Transactional(readOnly = true)
    public Set<DayOfWeek> getWorkingDays() {
        String raw = get("work.working_days", "MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY");
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> DayOfWeek.valueOf(s.toUpperCase()))
                .collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public List<AppSetting> listAll() {
        return repository.findAllByOrderBySettingKeyAsc();
    }

    @Transactional(readOnly = true)
    public Map<String, String> publicMap() {
        Map<String, String> values = new LinkedHashMap<>();
        repository.findAllByOrderBySettingKeyAsc().forEach(s -> values.put(s.getSettingKey(), s.getSettingValue()));
        return values;
    }

    @Transactional
    public AppSetting update(String key, String value) {
        AppSetting setting = repository.findById(key)
                .orElseThrow(() -> ApiException.notFound("Paramètre introuvable : " + key));
        validateValue(setting.getValueType(), value);
        String old = setting.getSettingValue();
        setting.setSettingValue(value.trim());
        setting.setUpdatedAt(java.time.Instant.now());
        setting.setUpdatedBy(CurrentUser.get().id());
        repository.save(setting);
        auditService.log("SETTING_UPDATED", "AppSetting", null, Map.of("key", key, "value", old), Map.of("key", key, "value", setting.getSettingValue()));
        return setting;
    }

    private void validateValue(String type, String value) {
        if (value == null || value.isBlank()) {
            throw ApiException.badRequest("La valeur du paramètre est obligatoire");
        }
        try {
            switch (type) {
                case "INTEGER" -> Integer.parseInt(value.trim());
                case "DECIMAL" -> new BigDecimal(value.trim());
                case "BOOLEAN" -> {
                    if (!value.trim().equalsIgnoreCase("true") && !value.trim().equalsIgnoreCase("false")) {
                        throw ApiException.badRequest("Valeur booléenne attendue (true/false)");
                    }
                }
                case "TIME" -> LocalTime.parse(value.trim());
                default -> {
                }
            }
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.badRequest("Valeur invalide pour un paramètre de type " + type);
        }
    }
}
