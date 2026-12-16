package com.iedev.flowmanager.domain.exception;

/**
 * Исключение, возникающее при попытке скачать недоступный результат конвертации.
 * Будет выбрасываться, если задача находится в состоянии PROCESSING или FAILED.
 */
public class ConversionResultNotAvailableException extends RuntimeException {
    public ConversionResultNotAvailableException(String message) {
        super(message);
    }
}
