package pl.srm.registrationapi.registration.service.management;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DepositRecordedEvent(String registrationCode, LocalDate paymentDate, BigDecimal amount) {
}
