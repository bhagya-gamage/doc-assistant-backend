package com.docassistant.service;

import com.docassistant.dto.Dtos.AuthResponse;
import com.docassistant.dto.Dtos.LoginRequest;
import com.docassistant.dto.Dtos.RegisterRequest;
import com.docassistant.dto.Dtos.UserResponse;
import com.docassistant.entity.UserAccount;
import com.docassistant.repository.UserRepository;
import com.docassistant.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final WorkspaceService workspaces;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt, WorkspaceService workspaces) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.workspaces = workspaces;
    }

    /** Creates the user and their personal workspace in one transaction. */
    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String email = req.email().strip().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        UserAccount user = users.saveAndFlush(
                new UserAccount(email, encoder.encode(req.password()), req.displayName().strip()));
        workspaces.create(user.getId(), "Personal workspace");
        return toAuth(user);
    }

    public AuthResponse login(LoginRequest req) {
        UserAccount user = users.findByEmailIgnoreCase(req.email().strip())
                .filter(u -> encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return toAuth(user);
    }

    public UserResponse me(UUID userId) {
        UserAccount user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
        return toUser(user);
    }

    private AuthResponse toAuth(UserAccount u) {
        return new AuthResponse(jwt.generate(u.getId(), u.getEmail()), toUser(u));
    }

    private static UserResponse toUser(UserAccount u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getDisplayName());
    }
}
