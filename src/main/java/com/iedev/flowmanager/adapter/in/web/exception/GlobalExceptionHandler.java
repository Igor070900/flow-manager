package com.iedev.flowmanager.adapter.in.web.exception;

import com.iedev.flowmanager.domain.exception.InvalidFileException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidFileException.class)
    public ResponseEntity<Void> handleInvalidFile(InvalidFileException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
    }
}