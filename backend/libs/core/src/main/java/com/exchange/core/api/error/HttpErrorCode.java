package com.exchange.core.api.error;

import org.springframework.http.HttpStatus;

public interface HttpErrorCode extends ErrorCode {

    HttpStatus getStatus();
}
