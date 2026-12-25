package io.github.samitovaekaterina.ilp.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.accept.HeaderContentNegotiationStrategy;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Settles before the work of an address whether the client takes its answer. */
@Configuration
class AnswerTypes implements WebMvcConfigurer {

    private final TakenTypes takenTypes = new TakenTypes();

    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer.strategies(List.of(takenTypes));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RefusalOfTheAnswer());
    }

    /** Reads the types a client takes and passes over the parameters it names for JSON. */
    private static final class TakenTypes extends HeaderContentNegotiationStrategy {

        @Override
        public List<MediaType> resolveMediaTypes(NativeWebRequest request) throws HttpMediaTypeNotAcceptableException {
            List<MediaType> named = super.resolveMediaTypes(request);
            // Who refuses JSON in another encoding says nothing of the one that is sent.
            List<MediaType> telling = named.stream()
                    .filter(type -> !isJsonInAnotherEncoding(type) || type.getQualityValue() > 0)
                    .toList();
            return (telling.isEmpty() ? named : telling)
                    .stream()
                            .map(type -> isJson(type) ? withoutParameters(type) : type)
                            .toList();
        }

        // The server writes JSON in UTF-8 only: with another encoding it would fail after the work of the address.
        private static boolean isJsonInAnotherEncoding(MediaType type) {
            Charset charset = type.getCharset();
            return isJson(type) && charset != null && !StandardCharsets.UTF_8.equals(charset);
        }

        private static boolean isJson(MediaType type) {
            return "json".equals(type.getSubtype()) || "json".equals(type.getSubtypeSuffix());
        }

        // JSON has no parameters, and what is left of them would be sent back in the answer, however long it is.
        private static MediaType withoutParameters(MediaType type) {
            return new MediaType(type.getType(), type.getSubtype(), type.getQualityValue());
        }
    }

    /** Refuses a request whose client gives the type of the answer the weight of zero. */
    private final class RefusalOfTheAnswer implements HandlerInterceptor {

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws HttpMediaTypeNotAcceptableException {
            // Only an address that names the type of its answer has this attribute.
            if (request.getAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE) instanceof Set<?> answers) {
                List<MediaType> taken = takenTypes.resolveMediaTypes(new ServletWebRequest(request));
                List<MediaType> named = answers.stream()
                        .filter(MediaType.class::isInstance)
                        .map(MediaType.class::cast)
                        .toList();
                if (named.stream().noneMatch(answer -> isTaken(answer, taken))) {
                    throw new HttpMediaTypeNotAcceptableException(named);
                }
            }
            return true;
        }

        // The most exact of the types that fit decides: "no JSON, but anything else" is a refusal of JSON.
        private static boolean isTaken(MediaType answer, List<MediaType> taken) {
            List<MediaType> fitting =
                    taken.stream().filter(type -> type.includes(answer)).toList();
            int most = fitting.stream()
                    .mapToInt(RefusalOfTheAnswer::exactness)
                    .max()
                    .orElse(0);
            return fitting.stream().anyMatch(type -> exactness(type) == most && type.getQualityValue() > 0);
        }

        private static int exactness(MediaType type) {
            if (type.isWildcardType()) {
                return 0;
            }
            return type.isWildcardSubtype() ? 1 : 2;
        }
    }
}
