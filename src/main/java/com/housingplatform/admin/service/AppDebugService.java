package com.housingplatform.admin.service;

import com.housingplatform.admin.dto.AppDebugDtos.Batch;
import com.housingplatform.admin.dto.AppDebugDtos.Receipt;
import com.housingplatform.admin.dto.AppDebugDtos.Row;
import com.housingplatform.admin.dto.AppDebugDtos.State;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * The app's debugging: an admin switches it on, phones with a testing build then send what failed,
 * in batches, and the admin reads it. Off, nothing a phone sends is kept.
 */
public interface AppDebugService {

    State state();

    State switchTo(boolean on);

    /** Keeps a phone's failures when debugging is on. */
    Receipt receive(Batch batch);

    Page<Row> failures(String q, String kind, Pageable pageable);

    /** Removes every report. */
    State clear();
}
