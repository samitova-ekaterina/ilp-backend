package io.github.samitovaekaterina.ilp.users;

import org.springframework.context.MessageSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/** The texts of the letters as the tests expect them, and the files of the project that hold them. */
public final class TestMailTexts {

    public static final String ENGLISH_SUBJECT_OF_TAKEN_EMAIL = "Someone tried to register with your address";

    public static final String ENGLISH_TEXT_OF_TAKEN_EMAIL =
            "Someone tried to create an ILP account with this e-mail address. An account with this address already"
                    + " exists, so nothing has changed. If it was you, sign in with this address as usual. If it was"
                    + " not you, you do not need to do anything.";

    // The Russian texts are written with the codes of their letters: a test that compares them with the file
    // then also checks that the file is read in the right encoding, whatever encoding the compiler reads this in.
    public static final String RUSSIAN_SUBJECT_OF_TAKEN_EMAIL =
            "\u041f\u043e\u043f\u044b\u0442\u043a\u0430 \u0440\u0435\u0433\u0438\u0441\u0442\u0440\u0430\u0446\u0438\u0438 \u0441 \u0432\u0430\u0448\u0438\u043c \u0430\u0434\u0440\u0435\u0441\u043e\u043c";

    public static final String RUSSIAN_TEXT_OF_TAKEN_EMAIL =
            "\u041a\u0442\u043e-\u0442\u043e \u043f\u043e\u043f\u044b\u0442\u0430\u043b\u0441\u044f \u0437\u0430\u0440\u0435\u0433\u0438\u0441\u0442\u0440\u0438\u0440\u043e\u0432\u0430\u0442\u044c\u0441\u044f \u0432 ILP \u0441 \u044d\u0442\u0438\u043c \u0430\u0434\u0440\u0435\u0441\u043e\u043c \u043f\u043e\u0447\u0442\u044b. "
                    + "\u0423\u0447\u0451\u0442\u043d\u0430\u044f \u0437\u0430\u043f\u0438\u0441\u044c \u0441 \u0442\u0430\u043a\u0438\u043c \u0430\u0434\u0440\u0435\u0441\u043e\u043c \u0443\u0436\u0435 \u0435\u0441\u0442\u044c, \u043f\u043e\u044d\u0442\u043e\u043c\u0443 \u043d\u0438\u0447\u0435\u0433\u043e \u043d\u0435 \u0438\u0437\u043c\u0435\u043d\u0438\u043b\u043e\u0441\u044c. "
                    + "\u0415\u0441\u043b\u0438 \u044d\u0442\u043e \u0431\u044b\u043b\u0438 \u0432\u044b, \u0432\u043e\u0439\u0434\u0438\u0442\u0435 \u0441 \u044d\u0442\u0438\u043c \u0430\u0434\u0440\u0435\u0441\u043e\u043c \u043a\u0430\u043a \u043e\u0431\u044b\u0447\u043d\u043e. "
                    + "\u0415\u0441\u043b\u0438 \u044d\u0442\u043e \u0431\u044b\u043b\u0438 \u043d\u0435 \u0432\u044b, \u0434\u0435\u043b\u0430\u0442\u044c \u043d\u0438\u0447\u0435\u0433\u043e \u043d\u0435 \u043d\u0443\u0436\u043d\u043e.";

    public static final String ENGLISH_SUBJECT_OF_EMAIL_CONFIRMATION = "Confirm your e-mail address in ILP";

    public static final String RUSSIAN_SUBJECT_OF_EMAIL_CONFIRMATION =
            "\u041f\u043e\u0434\u0442\u0432\u0435\u0440\u0434\u0438\u0442\u0435 \u0430\u0434\u0440\u0435\u0441 \u043f\u043e\u0447\u0442\u044b \u0432 ILP";

    public static final String ENGLISH_SUBJECT_OF_PASSWORD_RESET = "A new password for ILP";

    public static final String RUSSIAN_SUBJECT_OF_PASSWORD_RESET =
            "\u041d\u043e\u0432\u044b\u0439 \u043f\u0430\u0440\u043e\u043b\u044c \u0434\u043b\u044f ILP";

    public static final String ENGLISH_SUBJECT_OF_PASSWORD_CHANGED = "Your ILP password was changed";

    public static final String ENGLISH_TEXT_OF_PASSWORD_CHANGED =
            "The password of the ILP account with this address has just been changed. If you did it, you do not need"
                    + " to do anything. If it was not you, set a new password: choose \"Forgot password?\" on the ILP"
                    + " sign-in page.";

    public static final String RUSSIAN_SUBJECT_OF_PASSWORD_CHANGED =
            "\u041f\u0430\u0440\u043e\u043b\u044c \u0432 ILP \u0438\u0437\u043c\u0435\u043d\u0451\u043d";

    public static final String RUSSIAN_TEXT_OF_PASSWORD_CHANGED =
            "\u041f\u0430\u0440\u043e\u043b\u044c \u0443\u0447\u0451\u0442\u043d\u043e\u0439 \u0437\u0430\u043f\u0438\u0441\u0438 ILP \u0441 \u044d\u0442\u0438\u043c \u0430\u0434\u0440\u0435\u0441\u043e\u043c \u0442\u043e\u043b\u044c\u043a\u043e \u0447\u0442\u043e \u0438\u0437\u043c\u0435\u043d\u0451\u043d. "
                    + "\u0415\u0441\u043b\u0438 \u044d\u0442\u043e \u0441\u0434\u0435\u043b\u0430\u043b\u0438 \u0432\u044b, \u043d\u0438\u0447\u0435\u0433\u043e \u0434\u0435\u043b\u0430\u0442\u044c \u043d\u0435 \u043d\u0443\u0436\u043d\u043e. "
                    + "\u0415\u0441\u043b\u0438 \u044d\u0442\u043e \u0431\u044b\u043b\u0438 \u043d\u0435 \u0432\u044b, \u0437\u0430\u0434\u0430\u0439\u0442\u0435 \u043d\u043e\u0432\u044b\u0439 \u043f\u0430\u0440\u043e\u043b\u044c: \u043d\u0430 \u0441\u0442\u0440\u0430\u043d\u0438\u0446\u0435 \u0432\u0445\u043e\u0434\u0430 \u0432 ILP \u043d\u0430\u0436\u043c\u0438\u0442\u0435 \u00ab\u0417\u0430\u0431\u044b\u043b\u0438 \u043f\u0430\u0440\u043e\u043b\u044c?\u00bb.";

    private TestMailTexts() {}

    /** The English letter with a link to confirm the address, as it must come out with this link in it. */
    public static String englishTextOfEmailConfirmation(String link) {
        return "This address is given in an ILP account. To confirm it, open the link:\n" + link
                + "\nThe link works for 24 hours. If you did not register in ILP, you do not need to do anything.";
    }

    /** The same letter in Russian. */
    public static String russianTextOfEmailConfirmation(String link) {
        return "\u042d\u0442\u043e\u0442 \u0430\u0434\u0440\u0435\u0441 \u0443\u043a\u0430\u0437\u0430\u043d \u0432 \u0443\u0447\u0451\u0442\u043d\u043e\u0439 \u0437\u0430\u043f\u0438\u0441\u0438 ILP. \u0427\u0442\u043e\u0431\u044b \u043f\u043e\u0434\u0442\u0432\u0435\u0440\u0434\u0438\u0442\u044c \u0435\u0433\u043e, \u043e\u0442\u043a\u0440\u043e\u0439\u0442\u0435 \u0441\u0441\u044b\u043b\u043a\u0443:\n"
                + link
                + "\n\u0421\u0441\u044b\u043b\u043a\u0430 \u0434\u0435\u0439\u0441\u0442\u0432\u0443\u0435\u0442 24 \u0447\u0430\u0441\u0430. \u0415\u0441\u043b\u0438 \u0432\u044b \u043d\u0435 \u0440\u0435\u0433\u0438\u0441\u0442\u0440\u0438\u0440\u043e\u0432\u0430\u043b\u0438\u0441\u044c \u0432 ILP, \u043d\u0438\u0447\u0435\u0433\u043e \u0434\u0435\u043b\u0430\u0442\u044c \u043d\u0435 \u043d\u0443\u0436\u043d\u043e.";
    }

    /** The English letter with a link to set a new password, as it must come out with this link in it. */
    public static String englishTextOfPasswordReset(String link) {
        return "We have received a request to change the password of the ILP account with this address. To set a new"
                + " password, open the link:\n" + link
                + "\nThe link works for 1 hour and only once. If you did not ask for it, you do not need to do"
                + " anything: the password stays the same.";
    }

    /** The same letter in Russian. */
    public static String russianTextOfPasswordReset(String link) {
        return "\u041c\u044b \u043f\u043e\u043b\u0443\u0447\u0438\u043b\u0438 \u043f\u0440\u043e\u0441\u044c\u0431\u0443 \u0441\u043c\u0435\u043d\u0438\u0442\u044c \u043f\u0430\u0440\u043e\u043b\u044c \u0443\u0447\u0451\u0442\u043d\u043e\u0439 \u0437\u0430\u043f\u0438\u0441\u0438 ILP \u0441 \u044d\u0442\u0438\u043c \u0430\u0434\u0440\u0435\u0441\u043e\u043c. \u0427\u0442\u043e\u0431\u044b \u0437\u0430\u0434\u0430\u0442\u044c \u043d\u043e\u0432\u044b\u0439 \u043f\u0430\u0440\u043e\u043b\u044c, \u043e\u0442\u043a\u0440\u043e\u0439\u0442\u0435 \u0441\u0441\u044b\u043b\u043a\u0443:\n"
                + link
                + "\n\u0421\u0441\u044b\u043b\u043a\u0430 \u0434\u0435\u0439\u0441\u0442\u0432\u0443\u0435\u0442 1 \u0447\u0430\u0441 \u0438 \u0441\u0440\u0430\u0431\u0430\u0442\u044b\u0432\u0430\u0435\u0442 \u043e\u0434\u0438\u043d \u0440\u0430\u0437. \u0415\u0441\u043b\u0438 \u0432\u044b \u043d\u0435 \u043f\u0440\u043e\u0441\u0438\u043b\u0438 \u043c\u0435\u043d\u044f\u0442\u044c \u043f\u0430\u0440\u043e\u043b\u044c, \u043d\u0438\u0447\u0435\u0433\u043e \u0434\u0435\u043b\u0430\u0442\u044c \u043d\u0435 \u043d\u0443\u0436\u043d\u043e: \u043f\u0430\u0440\u043e\u043b\u044c \u043e\u0441\u0442\u0430\u043d\u0435\u0442\u0441\u044f \u043f\u0440\u0435\u0436\u043d\u0438\u043c.";
    }

    /** The files of the project read the way the application reads them: see spring.messages in application.yaml. */
    public static MessageSource source() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }
}
