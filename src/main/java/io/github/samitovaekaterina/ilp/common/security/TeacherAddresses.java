package io.github.samitovaekaterina.ilp.common.security;

import java.util.List;

/** The only list of what a teacher alone may use: a request of any method to these paths needs that role. */
public final class TeacherAddresses {

    // By path, not by method: Spring MVC answers HEAD with the method of GET, and a list by method would miss it.
    private static final List<String> PATHS = List.of(
            "/api/v1/groups",
            "/api/v1/groups/*",
            "/api/v1/groups/*/invitations",
            "/api/v1/groups/*/invitations/current",
            "/api/v1/groups/*/members/*");

    private TeacherAddresses() {}

    public static List<String> paths() {
        return PATHS;
    }
}
