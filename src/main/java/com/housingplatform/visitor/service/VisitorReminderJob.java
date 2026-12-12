package com.housingplatform.visitor.service;

/**
 * From the reminder date (two days before the expo by default) until the expo ends, every
 * registered visitor who has not had one gets the reminder with their badge, in batches each hour.
 */
public interface VisitorReminderJob {

    void run();
}
