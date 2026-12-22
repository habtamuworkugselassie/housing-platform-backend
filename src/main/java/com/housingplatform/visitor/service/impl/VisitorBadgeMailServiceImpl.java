package com.housingplatform.visitor.service.impl;

import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.mail.BrandedMailSender;
import com.housingplatform.shared.mail.MailLocale;
import com.housingplatform.visitor.domain.VisitorRegistration;
import com.housingplatform.visitor.repository.VisitorRegistrationRepository;
import com.housingplatform.visitor.service.VisitorBadgeMailService;
import com.housingplatform.visitor.util.QrCodes;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** See {@link VisitorBadgeMailService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class VisitorBadgeMailServiceImpl implements VisitorBadgeMailService {

    private final BrandedMailSender sender;
    private final VisitorRegistrationRepository repository;

    @Value("${app.mail.reply-to:}")
    private String replyTo;

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Override
    public String badgeUrl(VisitorRegistration v) {
        String site = frontendBaseUrl.replaceAll("/$", "");
        String prefix = MailLocale.isAmharic(v.getLocale()) ? site + "/am" : site;
        return prefix + "/badge/" + v.getCode();
    }

    @Override
    @Async
    public void sendBadge(VisitorRegistration v) {
        if (!sender.configured()) {
            log.warn("Mail not configured; badge {} for {} not emailed", v.getCode(), v.getEmail());
            return;
        }
        boolean ok = sender.send(build(v));
        if (ok) {
            repository
                    .findById(v.getId())
                    .ifPresent(
                            fresh -> {
                                fresh.setBadgeSentAt(LocalDateTime.now());
                                repository.save(fresh);
                            });
        }
    }

    /** The pre-expo reminder: same badge, different words. Marks the row once sent. */
    @Override
    public boolean sendReminder(VisitorRegistration v) {
        if (!sender.configured()) return false;
        boolean ok = sender.send(reminder(v));
        if (ok) {
            repository
                    .findById(v.getId())
                    .ifPresent(
                            fresh -> {
                                fresh.setReminderSentAt(LocalDateTime.now());
                                repository.save(fresh);
                            });
        }
        return ok;
    }

    @Override
    public BrandedMail reminder(VisitorRegistration v) {
        byte[] qr = QrCodes.png(badgeUrl(v), 440);
        boolean am = MailLocale.isAmharic(v.getLocale());
        String first = firstName(v.getFullName());
        if (am) {
            return BrandedMail.create()
                    .lang("am")
                    .to(v.getEmail())
                    .replyTo(replyTo)
                    .subject("ኤክስፖው በዚህ ሳምንት ነው · ባጅዎ " + v.getCode())
                    .preheader(
                            "{{expo_ethiopian_dates_short_am}} · AICC · ከ9:00 ጀምሮ። QR ኮዱን በመግቢያው ያሳዩ።")
                    .title("በዚህ ሳምንት እንገናኝ፣ " + first + "!")
                    .greeting("ሰላም " + first + "፣")
                    .paragraph(
                            "ኢትዮ ቢልድ ኮኔክት ኤክስፖ በዚህ ሳምንት ይጀምራል። ባጅዎ እነሆ፤ በመግቢያው ላይ ከስልክዎ ላይ QR ኮዱን ያሳዩ።")
                    .detail("ቀን", "{{expo_ethiopian_dates_am}} ({{expo_dates}})")
                    .detail("ቦታ", "አዲስ ዓለም አቀፍ ኮንቬንሽን ሴንተር (AICC)፣ አዲስ አበባ")
                    .detail("የባጅ ኮድ", v.getCode())
                    .inlineImage("badge", qr, "የመግቢያ QR ኮድ", v.getCode())
                    .cta("ባጅዎን ይክፈቱ", badgeUrl(v))
                    .closing("መግቢያ ነፃ ነው። ከዋናው መግቢያ የምዝገባ ሎቢ ይጀምሩ።");
        }
        return BrandedMail.create()
                .to(v.getEmail())
                .replyTo(replyTo)
                .subject("The expo is this week · your badge " + v.getCode())
                .preheader(
                        "{{expo_dates_short}} · AICC · doors from 9:00. Show the QR at the gate.")
                .title("See you this week, " + first + "!")
                .greeting("Hello " + first + ",")
                .paragraph(
                        "Ethio Build Connect Expo opens this week. Here is your badge again; show the QR code on your phone at the entrance.")
                .detail("Dates", "{{expo_dates}} ({{expo_ethiopian_dates}})")
                .detail("Venue", "Addis International Convention Center (AICC), Addis Ababa")
                .detail("Badge code", v.getCode())
                .inlineImage("badge", qr, "Entry QR code", v.getCode())
                .cta("Open your badge", badgeUrl(v))
                .closing("Entry is free. Start at the registration lobby by the main entrance.");
    }

    @Override
    public BrandedMail build(VisitorRegistration v) {
        byte[] qr = QrCodes.png(badgeUrl(v), 440);
        boolean am = MailLocale.isAmharic(v.getLocale());
        String first = firstName(v.getFullName());
        if (am) {
            return BrandedMail.create()
                    .lang("am")
                    .to(v.getEmail())
                    .replyTo(replyTo)
                    .subject("የኤክስፖ መግቢያ ባጅዎ · " + v.getCode())
                    .preheader(
                            "{{expo_ethiopian_dates_am}} · አዲስ ዓለም አቀፍ ኮንቬንሽን ሴንተር። ይህን QR በመግቢያው ያሳዩ።")
                    .title("ለኢትዮ ቢልድ ኮኔክት ኤክስፖ ተመዝግበዋል")
                    .greeting("ሰላም " + first + "፣")
                    .paragraph(
                            "እንኳን ደህና መጡ! ይህ የመግቢያ ባጅዎ ነው። በመግቢያው ላይ ከስልክዎ ላይ QR ኮዱን ያሳዩ፤ ህትመት አያስፈልግም።")
                    .detail("ስም", v.getFullName())
                    .detail("ድርጅት", v.getOrganization())
                    .detail("ቀን", "{{expo_ethiopian_dates_am}} ({{expo_dates}})")
                    .detail("ቦታ", "አዲስ ዓለም አቀፍ ኮንቬንሽን ሴንተር (AICC)፣ አዲስ አበባ")
                    .detail("የባጅ ኮድ", v.getCode())
                    .inlineImage("badge", qr, "የመግቢያ QR ኮድ", v.getCode())
                    .cta("ባጅዎን ይክፈቱ", badgeUrl(v))
                    .closing("ይህን ኢሜይል ያስቀምጡ ወይም ባጁን ያትሙ። ጥያቄ ካለዎት ይህን ኢሜይል ይመልሱ።")
                    .closing("ኢትዮ ቢልድ ኮኔክት ኤክስፖ · ድሪም ቲም ትሬዲንግ ኃ/የተ/የግ/ማህበር");
        }
        return BrandedMail.create()
                .to(v.getEmail())
                .replyTo(replyTo)
                .subject("Your expo visitor badge · " + v.getCode())
                .preheader(
                        "{{expo_dates}} · Addis International Convention Center. Show this QR at the gate.")
                .title("You are registered for Ethio Build Connect Expo")
                .greeting("Hello " + first + ",")
                .paragraph(
                        "Welcome! This is your visitor badge. Show the QR code on your phone at the entrance; no printing needed.")
                .detail("Name", v.getFullName())
                .detail("Organization", v.getOrganization())
                .detail("Dates", "{{expo_dates}} ({{expo_ethiopian_dates}})")
                .detail("Venue", "Addis International Convention Center (AICC), Addis Ababa")
                .detail("Badge code", v.getCode())
                .inlineImage("badge", qr, "Entry QR code", v.getCode())
                .cta("Open your badge", badgeUrl(v))
                .closing(
                        "Keep this email, or print the badge page. Reply to this email with any question.")
                .closing("Ethio Build Connect Expo · Dream Team Trading PLC");
    }

    private static String firstName(String full) {
        String f = full == null ? "" : full.trim();
        int sp = f.indexOf(' ');
        return sp > 0 ? f.substring(0, sp) : f;
    }
}
