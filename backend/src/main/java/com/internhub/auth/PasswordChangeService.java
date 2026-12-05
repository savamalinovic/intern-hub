package com.internhub.auth;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordChangeService {
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;

    public PasswordChangeService(AccountRepository accounts, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.passwords = passwords;
    }

    @Transactional
    public void change(AccountPrincipal principal, ChangeRequest request) {
        if (request == null || !valid(request.currentPassword()) || !valid(request.newPassword()) || request.newPassword().isBlank())
            throw new ChangeException(HttpStatus.BAD_REQUEST, "Unesite lozinke dužine do 128 znakova i najviše 72 UTF-8 bajta");
        var account = accounts.lockCompany(principal.id()).orElseThrow(() -> new ChangeException(HttpStatus.UNAUTHORIZED, "Prijavite se ponovo"));
        if (principal.role() != Role.COMPANY || account.credentialVersion() != principal.credentialVersion())
            throw new ChangeException(HttpStatus.UNAUTHORIZED, "Prijavite se ponovo");
        if (!passwords.matches(request.currentPassword(), account.passwordHash()))
            throw new ChangeException(HttpStatus.BAD_REQUEST, "Trenutna lozinka nije ispravna");
        if (request.currentPassword().equals(request.newPassword()))
            throw new ChangeException(HttpStatus.BAD_REQUEST, "Nova lozinka mora biti različita od trenutne");
        accounts.changePassword(account.id(), passwords.encode(request.newPassword()));
    }

    private static boolean valid(String value) {
        return value != null && !value.isEmpty() && value.length() <= 128 && value.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public record ChangeRequest(String currentPassword, String newPassword) {
        @Override public String toString() { return "ChangeRequest[credentials=redacted]"; }
    }
    public static final class ChangeException extends RuntimeException {
        private final HttpStatus status;
        ChangeException(HttpStatus status, String message) { super(message); this.status = status; }
        HttpStatus status() { return status; }
    }
}
