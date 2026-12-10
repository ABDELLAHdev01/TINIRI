package com.tiniri.mmo.auth;

import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,24}$");

    public record Credentials(String username, String password) {
    }

    public record AuthResponse(long accountId, String username, String token) {
    }

    private final AccountRepository accounts;
    private final TokenService tokens;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthController(AccountRepository accounts, TokenService tokens) {
        this.accounts = accounts;
        this.tokens = tokens;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<AuthResponse> register(@RequestBody Credentials body) {
        return Mono.fromCallable(() -> {
            String username = body.username() == null ? "" : body.username().trim();
            String password = body.password() == null ? "" : body.password();
            if (!USERNAME.matcher(username).matches()) {
                throw bad(HttpStatus.BAD_REQUEST, "Username must be 3-24 letters, digits or underscores");
            }
            if (password.length() < 8 || password.length() > 72) {
                throw bad(HttpStatus.BAD_REQUEST, "Password must be 8-72 characters");
            }
            try {
                Account account = accounts.create(username, encoder.encode(password));
                return new AuthResponse(account.id(), account.username(), tokens.issue(account.id()));
            } catch (DuplicateKeyException e) {
                throw bad(HttpStatus.CONFLICT, "Username already taken");
            }
        }).subscribeOn(Schedulers.boundedElastic());
    }

    @PostMapping("/login")
    public Mono<AuthResponse> login(@RequestBody Credentials body) {
        return Mono.fromCallable(() -> {
            String username = body.username() == null ? "" : body.username().trim();
            String password = body.password() == null ? "" : body.password();
            Account account = accounts.findByUsername(username).orElse(null);
            if (account == null || !encoder.matches(password, account.passwordHash())) {
                throw bad(HttpStatus.UNAUTHORIZED, "Invalid username or password");
            }
            accounts.touchLogin(account.id());
            return new AuthResponse(account.id(), account.username(), tokens.issue(account.id()));
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private static ResponseStatusException bad(HttpStatusCode status, String message) {
        return new ResponseStatusException(status, message);
    }
}
