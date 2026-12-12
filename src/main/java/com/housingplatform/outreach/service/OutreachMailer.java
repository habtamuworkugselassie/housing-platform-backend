package com.housingplatform.outreach.service;

import com.housingplatform.outreach.dto.MailOptions;
import com.housingplatform.outreach.dto.MailUpload;
import com.housingplatform.shared.mail.MailLocale;
import java.util.ArrayList;
import java.util.List;

/**
 * Sends one outreach email through the configured SMTP relay (Brevo in production): a plain-text
 * part, the branded HTML part, and the package PDFs as attachments. Returns the Message-ID so the
 * follow-up can thread onto it.
 */
public interface OutreachMailer {

    boolean configured();

    String from();

    String replyTo();

    /** Mailbox that gets a blind copy of every email sent to a contact; empty = none. */
    String copyTo();

    /**
     * @return the Message-ID header of the sent mail.
     */
    String send(
            String to,
            String subject,
            String bodyText,
            String locale,
            String registerUrl,
            String inReplyTo,
            MailOptions options)
            throws Exception;

    /**
     * @param blindCopy whether the copy mailbox gets a Bcc; false for admin test sends.
     * @return the Message-ID header of the sent mail.
     */
    String send(
            String to,
            String subject,
            String bodyText,
            String locale,
            String registerUrl,
            String inReplyTo,
            MailOptions options,
            boolean blindCopy)
            throws Exception;

    /**
     * @param blindCopy whether the copy mailbox gets a Bcc; false for admin test sends.
     * @return the Message-ID header of the sent mail.
     */
    String send(
            String to,
            String subject,
            String bodyText,
            String locale,
            String registerUrl,
            String inReplyTo,
            MailOptions options,
            boolean blindCopy,
            List<MailUpload> uploads)
            throws Exception;

    /** The HTML the mail would carry, for the admin preview. */
    String html(
            String subject,
            String bodyText,
            String locale,
            boolean includePackages,
            String registerUrl);

    static List<String> attachmentNames(String locale, MailOptions o) {
        String l = MailLocale.normalize(locale);
        List<String> names = new ArrayList<>();
        if (o.attachBrochure()) names.add("brochure-" + l + ".pdf");
        if (o.attachSponsorship()) names.add("sponsorship-" + l + ".pdf");
        if (o.attachAgreement()) names.add("agreement-" + l + ".pdf");
        return names;
    }

    static String displayName(String file) {
        String base = file.replace(".pdf", "");
        String lang = base.endsWith("-am") ? "Amharic" : "English";
        String kind =
                base.startsWith("brochure")
                        ? "Brochure"
                        : base.startsWith("sponsorship")
                                ? "Sponsorship packages"
                                : "Exhibitor agreement";
        return "Ethio Build Connect Expo - " + kind + " (" + lang + ").pdf";
    }
}
