package com.cinema.management.auth;

public class EmailAlreadyExistsException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public EmailAlreadyExistsException() {
		super("Email này đã được đăng ký");
	}

	public EmailAlreadyExistsException(String message) {
		super(message);
	}
}
