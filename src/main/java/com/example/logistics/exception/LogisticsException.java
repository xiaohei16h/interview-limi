package com.example.logistics.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class LogisticsException extends RuntimeException {

    public LogisticsException(String message) {
        super(message);
    }
}
