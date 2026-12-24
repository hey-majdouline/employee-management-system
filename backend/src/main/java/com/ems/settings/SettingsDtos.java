package com.ems.settings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public final class SettingsDtos {

    private SettingsDtos() {
    }

    public record SettingResponse(String key, String value, String type, String description) {
    }

    public record SettingUpdate(@NotBlank(message = "La clé est obligatoire") String key,
                                @NotBlank(message = "La valeur est obligatoire") String value) {
    }

    public record UpdateSettingsRequest(@NotEmpty(message = "Au moins un paramètre est requis") @Valid List<SettingUpdate> settings) {
    }
}
