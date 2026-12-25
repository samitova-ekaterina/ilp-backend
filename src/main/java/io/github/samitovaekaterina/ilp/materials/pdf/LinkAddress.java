package io.github.samitovaekaterina.ilp.materials.pdf;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.util.UriUtils;

/** Joins the address of a link to the common beginning a file names, as RFC 3986 asks. */
final class LinkAddress {

    // The scheme, the host with everything before the path, the path, the query and the part after "#".
    private static final Pattern PARTS =
            Pattern.compile("([A-Za-z][A-Za-z0-9+.-]*:)?(//[^/?#]*)?([^?#]*)(\\?[^#]*)?(#.*)?", Pattern.DOTALL);

    private static final Pattern FORBIDDEN = Pattern.compile("[^A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]+");

    private LinkAddress() {}

    /** Returns the whole address. An address with a scheme of its own is whole already and only loses its empty ends. */
    static String joined(String beginning, String address) {
        String named = VisibleText.withoutInvisibleEnds(address);
        Matcher base = PARTS.matcher(withoutForbiddenCharacters(VisibleText.withoutInvisibleEnds(beginning)));
        Matcher own = PARTS.matcher(withoutForbiddenCharacters(named));
        // Both match any text: every part of the pattern may be empty.
        if (!base.matches() || !own.matches() || base.group(1) == null || own.group(1) != null || named.isEmpty()) {
            return named;
        }
        String host = own.group(2);
        String path = own.group(3);
        String query = own.group(4);
        if (host != null) {
            path = withoutSteps(path);
        } else {
            host = orEmpty(base.group(2));
            if (path.isEmpty()) {
                path = base.group(3);
                query = query == null ? base.group(4) : query;
            } else {
                path = withoutSteps(path.startsWith("/") ? path : folderOf(base) + path);
            }
        }
        return base.group(1) + host + path + orEmpty(query) + orEmpty(own.group(5));
    }

    private static String folderOf(Matcher base) {
        String path = base.group(3);
        return path.isEmpty() && base.group(2) != null ? "/" : path.substring(0, path.lastIndexOf('/') + 1);
    }

    // "." means the same folder and ".." the one above it; above the first folder there is none.
    private static String withoutSteps(String path) {
        Deque<String> kept = new ArrayDeque<>();
        String[] parts = path.split("/", -1);
        for (int number = 0; number < parts.length; number++) {
            boolean isAStep = parts[number].equals(".") || parts[number].equals("..");
            if (!isAStep) {
                kept.addLast(parts[number]);
            } else if (parts[number].equals("..") && !kept.isEmpty()) {
                kept.removeLast();
                // Above the first folder the path goes on from its root, also when it did not begin there.
                if (kept.isEmpty()) {
                    kept.addLast("");
                }
            }
            // The place after the last step is a folder, and its address ends with a slash.
            if (isAStep && number == parts.length - 1) {
                kept.addLast("");
            }
        }
        return String.join("/", kept);
    }

    private static String orEmpty(String part) {
        return part == null ? "" : part;
    }

    // A space or a letter of another alphabet written as it is: an address has codes for them.
    private static String withoutForbiddenCharacters(String address) {
        return FORBIDDEN.matcher(address).replaceAll(found -> UriUtils.encode(found.group(), StandardCharsets.UTF_8));
    }
}
