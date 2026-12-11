package com.exchange.admin.bff.auth;

import com.exchange.admin.identity.AdminUser;
import com.exchange.admin.session.AdminSession;

public record Authenticated(AdminUser admin, AdminSession session) {

    public static final String ATTRIBUTE = "authenticatedAdmin";
}
