package com.aaa.myshop.config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.*;
import java.util.*;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Stops password guessing: after 5 failed logins, one computer has to wait 15 minutes before trying that user again.
 * Other computers can still log in as that user, so nobody can lock the owner out. Kept in memory only.
 */
class LoginLimit extends OncePerRequestFilter {
    static final int TRIES = 5;
    static final Duration WAIT = Duration.ofMinutes(15);
    private final Clock clock;
    private final Map<String, Tries> tries = new HashMap<>();

    private record Tries(int count, Instant until) {
    }

    LoginLimit(Clock clock) {
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean login = "POST".equals(request.getMethod()) && request.getRequestURI().equals(request.getContextPath() + "/login");
        if (login && !allow(key(request))) {
            response.sendRedirect(request.getContextPath() + "/login?locked");
            return;
        }
        chain.doFilter(request, response);
    }

    /** Counts a try before the password is checked, so many at the same moment cannot slip through. */
    private synchronized boolean allow(String key) {
        Instant now = clock.instant();
        tries.values().removeIf(t -> !t.until().isAfter(now));
        Tries before = tries.get(key);
        if (before != null && before.count() >= TRIES) {
            return false;
        }
        tries.put(key, new Tries(before == null ? 1 : before.count() + 1, now.plus(WAIT)));
        return true;
    }

    synchronized void succeeded(HttpServletRequest request) {
        tries.remove(key(request));
    }

    private static String key(HttpServletRequest request) {
        String user = Objects.requireNonNullElse(request.getParameter("username"), "").strip().toLowerCase(Locale.ROOT);
        return request.getRemoteAddr() + " " + user.substring(0, Math.min(user.length(), 40));
    }
}
