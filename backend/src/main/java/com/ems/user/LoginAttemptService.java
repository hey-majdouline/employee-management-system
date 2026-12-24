package com.ems.user;

import com.ems.user.entity.User;
import com.ems.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Enregistre les échecs de connexion dans une transaction indépendante (REQUIRES_NEW).
 * <p>
 * {@link AuthService#login} lève une exception 401/423 (RuntimeException) : sa transaction
 * serait donc annulée et l'incrément du compteur d'échecs (ainsi que le verrouillage)
 * seraient perdus. Cette opération doit être validée séparément avant de lever l'erreur.
 */
@Service
public class LoginAttemptService {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserRepository userRepository;

    public LoginAttemptService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Incrémente le compteur d'échecs et verrouille le compte pendant 15 minutes
     * au 5e échec consécutif.
     *
     * @return le numéro de la tentative qui vient d'échouer (1..5)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int registerFailure(Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        int attempts = user.getFailedLoginAttempts() + 1;
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(Instant.now().plus(LOCK_DURATION));
        } else {
            user.setFailedLoginAttempts(attempts);
        }
        userRepository.saveAndFlush(user);
        return attempts;
    }
}
