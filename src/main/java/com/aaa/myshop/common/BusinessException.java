package com.aaa.myshop.common;

/** A rule the user broke; the message is shown to them as is. */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) {
        super(message);
    }
}
