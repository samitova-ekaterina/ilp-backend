package io.github.samitovaekaterina.ilp;

import java.util.ArrayList;
import java.util.List;
import org.springframework.context.ApplicationContext;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;

/** Every path Spring MVC has mapped: controllers of the application, service addresses, the API description. */
public final class MappedPaths {

    private MappedPaths() {}

    // A part of a path that stands for any value is replaced by a value, so the path can be requested.
    public static List<String> of(ApplicationContext context) {
        List<String> paths = new ArrayList<>();
        for (RequestMappingInfoHandlerMapping mapping :
                context.getBeansOfType(RequestMappingInfoHandlerMapping.class).values()) {
            for (RequestMappingInfo info : mapping.getHandlerMethods().keySet()) {
                for (String pattern : info.getPatternValues()) {
                    paths.add(pattern.replaceAll("\\{[^}]*}", "x")
                            .replace("**", "x")
                            .replace("*", "x"));
                }
            }
        }
        return paths.stream().distinct().toList();
    }
}
