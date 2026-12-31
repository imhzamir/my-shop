package com.aaa.myshop.common;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Who is logged in, to record on what they change. */
public final class CurrentUser {
    private CurrentUser() {
    }

    /** The user name; null when the app itself acts, as at startup. */
    public static String name() {
        Authentication login = SecurityContextHolder.getContext().getAuthentication();
        return login == null ? null : login.getName();
    }
}
