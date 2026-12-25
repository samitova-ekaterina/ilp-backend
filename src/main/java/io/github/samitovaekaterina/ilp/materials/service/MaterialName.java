package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.users.service.DisplayName;
import java.util.regex.Pattern;

/** Makes the name of a material from the name of its file. */
final class MaterialName {

    // Some browsers send the whole path, with the separators of the user's system.
    private static final Pattern FOLDERS = Pattern.compile("^.*[/\\\\]", Pattern.DOTALL);

    private static final Pattern EXTENSION = Pattern.compile("\\.pdf$", Pattern.CASE_INSENSITIVE);

    private static final Pattern CONTROL_CHARACTERS = Pattern.compile("\\p{Cc}");

    private MaterialName() {}

    /** Returns the name without folders, the extension and control characters, cut to the length of a name. */
    static String of(String fileName) {
        String withoutFolders = FOLDERS.matcher(fileName).replaceFirst("");
        String visible = CONTROL_CHARACTERS.matcher(withoutFolders).replaceAll("");
        // By the spaces of the rule of names: a no-break space after the extension must not keep it in the name.
        String whole = DisplayName.withoutSpacesAtTheEdges(visible);
        return DisplayName.shortened(EXTENSION.matcher(whole).replaceFirst(""));
    }
}
