package com.housingplatform.outreach.service.impl;

import com.housingplatform.outreach.dto.MailOptions;
import com.housingplatform.outreach.dto.MailUpload;
import com.housingplatform.outreach.service.OutreachHtml;
import com.housingplatform.outreach.service.OutreachMailer;
import com.housingplatform.outreach.service.OutreachPackages;
import com.housingplatform.outreach.service.OutreachProperties;
import com.housingplatform.shared.service.ExpoDatesService;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/** See {@link OutreachMailer}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutreachMailerImpl implements OutreachMailer {

    private final JavaMailSender mailSender;
    private final OutreachProperties props;
    private final ExpoDatesService expoDates;

    @Value("${app.mail.from:${spring.mail.username:}}")
    private String defaultFrom;

    @Value("${app.mail.reply-to:}")
    private String defaultReplyTo;

    @Value("${app.mail.logo-url:}")
    private String logoUrl;

    @Override
    public boolean configured() {
        return !from().isBlank();
    }

    @Override
    public String from() {
        return props.getSenderEmail().isBlank()
                ? (defaultFrom == null ? "" : defaultFrom)
                : props.getSenderEmail();
    }

    @Override
    public String replyTo() {
        return props.getReplyTo().isBlank()
                ? (defaultReplyTo == null ? "" : defaultReplyTo)
                : props.getReplyTo();
    }

    /** Mailbox that gets a blind copy of every email sent to a contact; empty = none. */
    @Override
    public String copyTo() {
        return props.getCopyTo().isBlank() ? replyTo() : props.getCopyTo().trim();
    }

    /**
     * @return the Message-ID header of the sent mail.
     */
    @Override
    public String send(
            String to,
            String subject,
            String bodyText,
            String locale,
            String registerUrl,
            String inReplyTo,
            MailOptions options)
            throws Exception {
        return send(
                to, subject, bodyText, locale, registerUrl, inReplyTo, options, true, List.of());
    }

    /**
     * @param blindCopy whether the copy mailbox gets a Bcc; false for admin test sends.
     * @return the Message-ID header of the sent mail.
     */
    @Override
    public String send(
            String to,
            String subject,
            String bodyText,
            String locale,
            String registerUrl,
            String inReplyTo,
            MailOptions options,
            boolean blindCopy)
            throws Exception {
        return send(
                to,
                subject,
                bodyText,
                locale,
                registerUrl,
                inReplyTo,
                options,
                blindCopy,
                List.of());
    }

    /**
     * @param blindCopy whether the copy mailbox gets a Bcc; false for admin test sends.
     * @return the Message-ID header of the sent mail.
     */
    @Override
    public String send(
            String to,
            String subject,
            String bodyText,
            String locale,
            String registerUrl,
            String inReplyTo,
            MailOptions options,
            boolean blindCopy,
            List<MailUpload> uploads)
            throws Exception {
        String site = props.getSiteUrl().replaceAll("/$", "");
        String logo =
                logoUrl == null || logoUrl.isBlank()
                        ? site + "/images/branding/ethio-build-connect-wordmark.png"
                        : logoUrl;
        String messageId = "<outreach-" + UUID.randomUUID() + "@" + domainOf(from()) + ">";

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper =
                new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
        helper.setFrom(
                new InternetAddress(from(), props.getSenderName(), StandardCharsets.UTF_8.name()));
        helper.setTo(to);
        if (!replyTo().isBlank()) helper.setReplyTo(replyTo());
        String copy = copyTo();
        if (blindCopy && !copy.isBlank() && !copy.equalsIgnoreCase(to.trim())) helper.setBcc(copy);
        helper.setSubject(subject);
        String text =
                bodyText.trim()
                        + (options.includePackages()
                                ? "\n\n" + OutreachPackages.plainText(locale)
                                : "")
                        + "\n";
        helper.setText(
                text, html(subject, bodyText, locale, options.includePackages(), registerUrl));
        message.setHeader("Message-ID", messageId);
        if (inReplyTo != null && !inReplyTo.isBlank()) {
            message.setHeader("In-Reply-To", inReplyTo);
            message.setHeader("References", inReplyTo);
        }
        for (String name : OutreachMailer.attachmentNames(locale, options)) {
            ClassPathResource res = new ClassPathResource("outreach/attachments/" + name);
            if (res.exists()) {
                helper.addAttachment(OutreachMailer.displayName(name), res, "application/pdf");
            } else {
                log.warn("Outreach attachment missing: {}", name);
            }
        }
        for (MailUpload u : uploads) {
            helper.addAttachment(
                    u.name(),
                    new org.springframework.core.io.ByteArrayResource(u.data()),
                    u.contentType());
        }
        mailSender.send(message);
        log.info("Outreach mail '{}' sent to {}", subject, to);
        return messageId;
    }

    /** The HTML the mail would carry, for the admin preview. */
    @Override
    public String html(
            String subject,
            String bodyText,
            String locale,
            boolean includePackages,
            String registerUrl) {
        String site = props.getSiteUrl().replaceAll("/$", "");
        String logo =
                logoUrl == null || logoUrl.isBlank()
                        ? site + "/images/branding/ethio-build-connect-wordmark.png"
                        : logoUrl;
        return expoDates
                .current()
                .fill(
                        OutreachHtml.render(
                                subject,
                                bodyText,
                                locale,
                                includePackages,
                                registerUrl,
                                site,
                                logo));
    }

    private static String domainOf(String email) {
        int at = email.indexOf('@');
        return at < 0 ? "ethiobuildconnect.et" : email.substring(at + 1);
    }
}
