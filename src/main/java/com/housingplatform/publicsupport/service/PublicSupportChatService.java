package com.housingplatform.publicsupport.service;

import com.housingplatform.publicsupport.dto.PublicSupportChatRequest;
import com.housingplatform.publicsupport.dto.PublicSupportChatResponse;

public interface PublicSupportChatService {

    void logSupportChatConfig();

    PublicSupportChatResponse reply(PublicSupportChatRequest request);
}
