package com.housingplatform.reservation.dto;

/** Row positions on page 1 (the "bottom" of each label line, from the page top). */
public record AgreementLayout(
        String template,
        String boothMap,
        float agreementNoX,
        float agreementNoBottom,
        float dateX,
        float dateBottom,
        float company,
        float tradeName,
        float address,
        float contact,
        float position,
        float phone,
        float email,
        float tin,
        float boothNo,
        float hall,
        float row,
        float size,
        float dimension,
        float typeBoxTop,
        float[] typeBoxX, // standard, corner, premium, raw
        float rate,
        float area,
        float subtotal,
        float vatPercentX,
        float vat,
        float total,
        float firstPctX,
        float secondPctX, // 0 when the edition has no second-payment field
        float finalDateX,
        float scheduleBottom,
        float[] tableRowBottoms, // page 2 allocation record, rows 1..5
        float[] tableColX, // booth id, hall/row, type, size, price
        float totalAreaX,
        float totalValueX,
        float totalsBottom) {}
