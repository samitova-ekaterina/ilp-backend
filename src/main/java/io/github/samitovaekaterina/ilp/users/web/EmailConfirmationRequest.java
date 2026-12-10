package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmailConfirmationRequest(
        @NotBlank @Size(max = 100) String value) {

    // Without the value: this text may reach the log, and the value opens the link.
    @Override
    public String toString() {
        return "EmailConfirmationRequest[...]";
    }
}
