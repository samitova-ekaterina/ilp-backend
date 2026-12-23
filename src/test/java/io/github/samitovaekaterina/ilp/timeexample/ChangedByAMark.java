package io.github.samitovaekaterina.ilp.timeexample;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.data.annotation.LastModifiedDate;

/** A mark with the mark of Spring Data inside: the library fills such a field when the row is last changed. */
@Retention(RetentionPolicy.RUNTIME)
@LastModifiedDate
public @interface ChangedByAMark {}
