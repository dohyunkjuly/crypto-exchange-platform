package com.exchange.admin.bff.auth.dto;

public record LoginView(String next) {

    public static final String CODE = "CODE";
    public static final String ENROL = "ENROL";
}
