package web.dto;

import java.math.BigDecimal;
import java.util.List;
import model.ATV;
import model.CorporateATV;
import model.PromoCode;

public record RentalResponse(
    String email,
    String phone,
    String ownerName,
    String type,
    String planName,
    BigDecimal basePrice,
    int licensesCount,
    List<CreateSubscriptionRequest.Option> options,
    List<PromoCode> promoCodes,
    BigDecimal balance,
    boolean paid) {

  public static RentalResponse from(ATV rental) {
    int count = rental instanceof CorporateATV company ? company.getActiveVehiclesCount() : 1;
    return new RentalResponse(
        rental.getEmail(),
        rental.getPhone(),
        rental.getOwner(),
        rental instanceof CorporateATV ? "CORPORATE" : "USER",
        rental.getTariff(),
        rental.getBasePrice(),
        count,
        rental.getAppliedGear().stream()
            .map(item -> new CreateSubscriptionRequest.Option(
                item.gear().getName(), item.gear().getHourlyPrice(), item.hours()))
            .toList(),
        rental.getAppliedPromos(),
        rental.getBalance(),
        rental.isPaid());
  }
}
