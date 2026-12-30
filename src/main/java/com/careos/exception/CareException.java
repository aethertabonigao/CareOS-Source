package com.careos.exception;
public final class CareException extends RuntimeException {
    public CareException(String message) { super(message); }
    public CareException(String message, Throwable cause) { super(message, cause); }
}
