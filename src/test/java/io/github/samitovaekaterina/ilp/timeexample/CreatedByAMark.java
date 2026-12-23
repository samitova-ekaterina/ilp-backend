package io.github.samitovaekaterina.ilp.timeexample;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.data.annotation.CreatedDate;

/** A mark with the mark of Spring Data inside: the library fills such a field when the row is first saved. */
@Retention(RetentionPolicy.RUNTIME)
@CreatedDate
public @interface CreatedByAMark {}
