package com.housingplatform.publicsupport;

import com.housingplatform.publicsupport.dto.PublicSupportChatRequest;
import com.housingplatform.publicsupport.dto.PublicSupportChatResponse;

public interface PublicSupportChatService {

    void logSupportChatConfig();

    PublicSupportChatResponse reply(PublicSupportChatRequest request);
}
