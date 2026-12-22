package com.housingplatform.shared.service;

import java.time.LocalDate;

/** The Expo's dates: a setting a super admin edits. Read them here, never write them in a text. */
public interface ExpoDatesService {

    ExpoDates current();

    ExpoDates update(LocalDate start, LocalDate end);
}
