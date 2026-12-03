package web.dto;

import java.math.BigDecimal;
import java.util.List;

public record CreateSubscriptionRequest(
    String email,
    String phone,
    String ownerName,
    String type,
    String planName,
    BigDecimal basePrice,
    Integer licensesCount,
    List<Option> options,
    BigDecimal balance) {

  public record Option(String name, BigDecimal hourlyPrice, int hours) {}
}
