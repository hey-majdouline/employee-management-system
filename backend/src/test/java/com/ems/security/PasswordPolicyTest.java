package com.ems.security;

import com.ems.common.exception.ApiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Politique de mot de passe et générateur de mot de passe temporaire")
class PasswordPolicyTest {

    @Test
    @DisplayName("accepte un mot de passe de 12 caractères avec 3 catégories")
    void acceptsValidPassword() {
        assertThatCode(() -> PasswordPolicy.validate("Abcdef123456")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("Abcdefgh12!@")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("Abcdefgh123!")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("refuse un mot de passe trop court ou nul")
    void rejectsShortPassword() {
        assertThatThrownBy(() -> PasswordPolicy.validate("Abcdef12345"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("au moins 12 caractères")
                .extracting(e -> ((ApiException) e).getStatus().value())
                .isEqualTo(400);
        assertThatThrownBy(() -> PasswordPolicy.validate(null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("refuse un mot de passe n'ayant que 2 catégories")
    void rejectsTooFewCategories() {
        assertThatThrownBy(() -> PasswordPolicy.validate("abcdef123456"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("3 catégories");
        assertThatThrownBy(() -> PasswordPolicy.validate("ABCDEFGHIJKL"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("123456789012"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("le générateur produit 16 caractères conformes à la politique, uniques")
    void generatorProducesCompliantPasswords() {
        Set<String> generated = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String password = PasswordGenerator.generate();
            assertThat(password).hasSize(16);
            assertThatCode(() -> PasswordPolicy.validate(password)).doesNotThrowAnyException();
            assertThat(password.chars().anyMatch(Character::isLowerCase)).isTrue();
            assertThat(password.chars().anyMatch(Character::isUpperCase)).isTrue();
            assertThat(password.chars().anyMatch(Character::isDigit)).isTrue();
            assertThat(password.chars().anyMatch(c -> !Character.isLetterOrDigit(c))).isTrue();
            generated.add(password);
        }
        assertThat(generated).hasSize(200);
    }
}
