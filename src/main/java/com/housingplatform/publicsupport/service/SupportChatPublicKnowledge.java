package com.housingplatform.publicsupport.service;

/**
 * What the chat agent may know beyond properties and companies, read from the same services the
 * public pages use: the Expo's dates, buildings, products and services, open tenders, the
 * verification levels and the site's public addresses. Nothing an account owns is read here.
 */
public interface SupportChatPublicKnowledge {

    /**
     * Facts that are true whatever was asked (the Expo's dates, the verification levels, the
     * addresses of the public pages). Short, and placed first so they are never cut off.
     */
    String standingFacts();

    /** Buildings, products and services, and open tenders that match the question; may be empty. */
    String matching(String userMessage);
}
