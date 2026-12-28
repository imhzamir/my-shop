package com.aaa.myshop.user;

import com.aaa.myshop.common.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Accounts and logins. Changing an account logs that user out, so old rights never linger in a session. */
@Service
@Transactional
public class UserService implements UserDetailsService {
    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final SessionRegistry sessions;

    UserService(AppUserRepository users, PasswordEncoder encoder, SessionRegistry sessions) {
        this.users = users;
        this.encoder = encoder;
        this.sessions = sessions;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        AppUser u = users.findByUsername(normal(username)).orElseThrow(() -> new UsernameNotFoundException("Unknown user"));
        return User.withUsername(u.getUsername()).password(u.getPasswordHash()).roles(u.getRole().name())
                .disabled(!u.isActive()).build();
    }

    public AppUser add(String username, String fullName, String password, Role role) {
        String name = normal(Check.required(username, "User name", 30));
        if (!name.matches("[a-z0-9._-]{3,30}")) {
            throw new BusinessException("User name must be 3 to 30 English letters, digits, dots or dashes.");
        }
        if (users.findByUsername(name).isPresent()) {
            throw new BusinessException("There is already a user called " + name + ".");
        }
        return users.save(new AppUser(name, Check.required(fullName, "Full name", 80), hash(password), role));
    }

    /** Nobody can demote or switch off their own account, so the shop always keeps a working admin. */
    public void change(Long id, String fullName, Role role, boolean active, String currentUsername) {
        AppUser user = get(id);
        String name = Check.required(fullName, "Full name", 80);
        boolean rightsChanged = user.getRole() != role || user.isActive() != active;
        if (rightsChanged && user.getUsername().equals(currentUsername)) {
            throw new BusinessException("You cannot change the type of your own account or switch it off.");
        }
        user.change(name, role, active);
        if (rightsChanged) {
            logOut(user, null);
        }
    }

    public void resetPassword(Long id, String password) {
        AppUser user = get(id);
        user.setPasswordHash(hash(password));
        logOut(user, null);
    }

    public void changeOwnPassword(String username, String current, String password, String sessionId) {
        AppUser user = users.findByUsername(username).orElseThrow(() -> new NotFoundException("User"));
        if (current == null || !encoder.matches(current, user.getPasswordHash())) {
            throw new BusinessException("The current password is wrong.");
        }
        user.setPasswordHash(hash(password));
        logOut(user, sessionId);
    }

    @Transactional(readOnly = true)
    public AppUser get(Long id) {
        return users.findById(id).orElseThrow(() -> new NotFoundException("User"));
    }

    /** Creates the first admin, or gives an existing one a new password. Used only at startup. */
    void ensureAdmin(String username, String password) {
        String name = normal(username);
        users.findByUsername(name).ifPresentOrElse(u -> {
            u.setPasswordHash(encoder.encode(password));
            u.change(u.getFullName(), Role.ADMIN, true);
        }, () -> users.save(new AppUser(name, "Owner", encoder.encode(password), Role.ADMIN)));
    }

    private void logOut(AppUser user, String exceptSessionId) {
        UserDetails principal = User.withUsername(user.getUsername()).password("").roles().build();
        for (SessionInformation s : sessions.getAllSessions(principal, false)) {
            if (!s.getSessionId().equals(exceptSessionId)) {
                s.expireNow();
            }
        }
    }

    private String hash(String password) {
        if (password == null || password.length() < 8) {
            throw new BusinessException("The password must have at least 8 characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException("The password is too long.");
        }
        return encoder.encode(password);
    }

    private static String normal(String username) {
        return username.strip().toLowerCase(Locale.ROOT);
    }
}
