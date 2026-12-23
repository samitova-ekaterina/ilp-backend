package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.GlobalExceptionHandler;
import io.github.samitovaekaterina.ilp.materials.service.MaterialUpload;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Writes every refusal of an upload to the event log, also one given before the upload itself begins. */
@Component
public class UploadRefusalLog extends OncePerRequestFilter {

    private static final EventLog EVENTS = EventLog.of(UploadRefusalLog.class);

    private static final RequestMatcher UPLOAD =
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, MaterialController.ADDRESS);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !UPLOAD.matches(request);
    }

    // The server itself refuses a file over the limit and a broken form: no class of the upload sees them.
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(request, response);
        // A failure of the server is not a refusal: it has a line of its own with the cause.
        if (request.getAttribute(GlobalExceptionHandler.REASON_ATTRIBUTE) instanceof ErrorCode reason
                && !reason.getStatus().is5xxServerError()) {
            EVENTS.refusal(MaterialUpload.MATERIAL_UPLOAD, reason, (Long)
                    request.getAttribute(SignedInUser.REQUEST_ATTRIBUTE));
        }
    }
}
