package com.exchange.bff.common.mail;

public interface Mailer {

    void send(String to, String subject, String body);
}
