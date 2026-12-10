package com.example.chatapp.service;

import com.example.chatapp.model.UserAccount;
import com.example.chatapp.repository.UserAccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

@Service
public class RegistrationService {
    private final UserAccountRepository users;
    private final PasswordEncoder passwordEncoder;

    public RegistrationService(UserAccountRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    public UserAccount register(String requestedUsername, String password) {
        if (requestedUsername == null || !requestedUsername.matches("[A-Za-z0-9_]{3,32}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "username must be 3-32 letters, numbers or underscores");
        }
        if (password == null || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "password must be at least 8 characters and at most 72 UTF-8 bytes");
        }

        String username = requestedUsername.toLowerCase(Locale.ROOT);
        if (users.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "username is already registered");
        }
        try {
            return users.saveAndFlush(new UserAccount(username, passwordEncoder.encode(password)));
        } catch (DataIntegrityViolationException race) {
            // The unique database constraint also protects simultaneous registration attempts.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "username is already registered");
        }
    }

    public boolean isRegistered(String requestedUsername) {
        if (requestedUsername == null || !requestedUsername.matches("[A-Za-z0-9_]{3,32}")) return false;
        return users.existsByUsername(requestedUsername.toLowerCase(Locale.ROOT));
    }

    /** Returns the account only when the supplied password matches its stored BCrypt hash. */
    public Optional<UserAccount> authenticate(String requestedUsername, String password) {
        if (requestedUsername == null || password == null || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return Optional.empty();
        }

        String username = requestedUsername.trim();
        if (!username.matches("[A-Za-z0-9_]{3,32}")) {
            return Optional.empty();
        }

        return users.findByUsername(username.toLowerCase(Locale.ROOT))
                .filter(account -> passwordEncoder.matches(password, account.getPasswordHash()));
    }
}
