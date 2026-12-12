package com.housingplatform.outreach.service;

import com.housingplatform.outreach.dto.MailReply;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Looks in the reply-to mailbox (IMAP, e.g. the expo Gmail with an app password) for messages from
 * a contact since we last wrote to them. IMAP (993) is reachable from the droplet; only the SMTP
 * ports are blocked there.
 */
public interface OutreachReplyReader {

    boolean configured();

    List<MailReply> repliesFrom(String contactEmail, LocalDateTime since) throws Exception;
}
