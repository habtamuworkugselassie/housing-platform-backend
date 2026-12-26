package com.housingplatform.publicsupport.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

@Data
public class PublicSupportChatRequest {

    @NotEmpty
    @Size(max = 24)
    @Valid
    private List<ChatMessageDto> messages;

    /**
     * The language the reader's screen is in ("en", "am"), when the client knows it. The agent then
     * answers in it; without it, it follows the language of the question.
     */
    @Size(max = 8)
    private String locale;

    /**
     * Where the reader is: "app" for the mobile app, anything else (or nothing) for the website.
     * The two have different menus, so directions are given for the one in use.
     */
    @Size(max = 16)
    private String channel;
}
