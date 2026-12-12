package io.github.samitovaekaterina.ilp.mail.service;

/** A letter to send: the recipient, the subject and the text. */
public record Mail(String to, String subject, String text) {}
