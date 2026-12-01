package com.housingplatform.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos.ReserveRequest;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.AgreementPdfService;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.ReservationService;
import java.math.BigDecimal;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AgreementPdfServiceIT extends BaseIntegrationTest {

  @Autowired SponsorshipRepository packages;
  @Autowired ReservationService reservations;
  @Autowired SponsorshipReservationRepository reservationRepo;
  @Autowired BoothService booths;
  @Autowired com.housingplatform.reservation.repository.BoothRepository boothRepo;
  @Autowired AgreementPdfService agreements;

  @Test
  void fillsBothEditionsWithTheReservation() throws Exception {
    Sponsorship pkg =
        packages.save(
            Sponsorship.builder()
                .name("IT Gold " + System.nanoTime())
                .type(Sponsorship.SponsorshipType.GOLD)
                .basePrice(new BigDecimal("900000"))
                .status(Sponsorship.SponsorshipStatus.ACTIVE)
                .build());
    ReserveRequest req = new ReserveRequest();
    req.setSponsorshipId(pkg.getId());
    req.setCompany("Abay Steel PLC");
    req.setContactName("Hana Bekele");
    req.setEmail("hana-" + System.nanoTime() + "@example.com");
    req.setPhone("0911000000");
    req.setTin("0012345678");
    req.setLocale("en");
    String reference = reservations.reserve(req).getReference();
    SponsorshipReservation r = reservationRepo.findByReferenceIgnoreCase(reference).orElseThrow();
    for (String code : List.of("B104", "B105")) {
      if (boothRepo.findByCodeInIgnoreCase(List.of(code)).isEmpty())
        boothRepo.save(
            com.housingplatform.reservation.domain.Booth.builder()
                .code(code)
                .block("B")
                .mapCol(code.equals("B104") ? 1 : 2)
                .mapRow(2)
                .boothType(com.housingplatform.reservation.domain.Booth.Type.STANDARD)
                .sizeSqm(9)
                .status(com.housingplatform.reservation.domain.Booth.Status.AVAILABLE)
                .build());
    }
    booths.hold(r, List.of("B104", "B105"));

    for (boolean am : new boolean[] {false, true}) {
      byte[] pdf = agreements.render(r, am);
      assertThat(pdf).isNotEmpty();
      String dump = System.getProperty("agreement.dump");
      if (dump != null)
        java.nio.file.Files.write(
            java.nio.file.Path.of(dump, "agreement-" + (am ? "am" : "en") + ".pdf"), pdf);
      try (PDDocument doc = Loader.loadPDF(pdf)) {
        assertThat(doc.getNumberOfPages()).isEqualTo(2);
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(1);
        stripper.setEndPage(1);
        String text = stripper.getText(doc);
        assertThat(text)
            .contains(reference)
            .contains("Abay Steel PLC")
            .contains("Hana Bekele")
            .contains("0911000000")
            .contains("0012345678")
            .contains("B104, B105")
            .contains("18") // two 9 m² booths
            .contains("900,000")
            .contains("135,000") // 15% VAT
            .contains("1,035,000");
      }
    }
  }
}
