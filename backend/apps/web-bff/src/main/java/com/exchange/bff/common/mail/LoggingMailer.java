package com.exchange.bff.common.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** The body holds a live code, so production must configure a real {@link Mailer}. */
@Component
@ConditionalOnProperty(name = "exchange.mail.mode", havingValue = "log", matchIfMissing = true)
public class LoggingMailer implements Mailer {

    private static final Logger log = LoggerFactory.getLogger(LoggingMailer.class);

    @Override
    public void send(String to, String subject, String body) {
        log.warn("NO MAILER CONFIGURED -- logging instead of sending.\n"
                + "  to:      {}\n"
                + "  subject: {}\n"
                + "  body:\n{}", to, subject, body);
    }
}
