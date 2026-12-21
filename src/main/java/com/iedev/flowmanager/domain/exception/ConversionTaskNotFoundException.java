package com.iedev.flowmanager.domain.exception;

/**
 * Исключение, возникающее при отсутствии задачи конвертации.
 */
public class ConversionTaskNotFoundException extends RuntimeException {

    public ConversionTaskNotFoundException(String message) {
        super(message);
    }
}