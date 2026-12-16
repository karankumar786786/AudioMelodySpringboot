package me.one_org.melody.Admin.Common;

import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Sirf Admin package ke controllers ke errors: AdminApiException ka status + body seedha bhejo.
 * GlobalExceptionHandler (app API wala) se pehle chalta hai, taaki admin JSON shape Django jaisa rahe.
 */
@RestControllerAdvice(basePackages = "me.one_org.melody.Admin")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AdminErrorAdvice {

    @ExceptionHandler(AdminApiException.class)
    public ResponseEntity<Map<String, Object>> handle(AdminApiException e) {
        return ResponseEntity.status(e.status()).body(e.body());
    }

    /** Body JSON hi nahi tha (ya galat type) - Django 400 deta tha. */
    @ExceptionHandler({HttpMessageNotReadableException.class, NumberFormatException.class})
    public ResponseEntity<Map<String, Object>> badBody(Exception e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "Invalid request body"));
    }
}
