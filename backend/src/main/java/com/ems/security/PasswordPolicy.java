package com.ems.security;

import com.ems.common.exception.ApiException;

/**
 * Politique de mot de passe : au moins 12 caractères et au moins 3 catégories parmi
 * minuscules, majuscules, chiffres, caractères spéciaux.
 */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    public static void validate(String password) {
        if (password == null || password.length() < 12) {
            throw ApiException.badRequest("Le mot de passe doit contenir au moins 12 caractères");
        }
        int categories = 0;
        if (password.chars().anyMatch(Character::isLowerCase)) categories++;
        if (password.chars().anyMatch(Character::isUpperCase)) categories++;
        if (password.chars().anyMatch(Character::isDigit)) categories++;
        if (password.chars().anyMatch(c -> !Character.isLetterOrDigit(c))) categories++;
        if (categories < 3) {
            throw ApiException.badRequest("Le mot de passe doit contenir au moins 3 catégories parmi : minuscules, majuscules, chiffres, caractères spéciaux");
        }
    }
}
