package com.example.expenses;

import com.example.expenses.Dtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final RefreshTokenService refreshTokens;
    private final CategoryService categories;

    public AuthController(UserRepository users, PasswordEncoder encoder, JwtService jwt,
                          RefreshTokenService refreshTokens, CategoryService categories) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.refreshTokens = refreshTokens;
        this.categories = categories;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public AuthResponse register(@Valid @RequestBody RegisterRequest req) {
        String email = normalize(req.email());
        if (users.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }
        User user = users.save(new User(email, encoder.encode(req.password())));
        categories.seedDefaults(user);
        return respond(user);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        // Same message for unknown email and wrong password, so accounts can't be enumerated.
        User user = users.findByEmail(normalize(req.email()))
                .filter(u -> encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return respond(user);
    }

    /** Trades a refresh token for a new access token and a new refresh token (the old one stops working). */
    @PostMapping("/refresh")
    @Transactional
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest req) {
        Long userId = refreshTokens.consume(req.refreshToken()).orElseThrow(this::expired);
        User user = users.findById(userId).orElseThrow(this::expired);
        return respond(user);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest req) {
        refreshTokens.revoke(req.refreshToken());
    }

    private AuthResponse respond(User user) {
        return new AuthResponse(jwt.generate(user), refreshTokens.issue(user.getId()), user.getEmail());
    }

    private ResponseStatusException expired() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session expired. Please sign in again.");
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase();
    }
}
