package web;

import billing.ATVClub;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import model.ATV;
import model.CorporateATV;
import model.ProtectiveGear;
import model.UserATV;
import web.dto.CreateSubscriptionRequest;
import web.dto.PaymentRequest;
import web.dto.RentalResponse;

public final class SubscriptionController {
  private static final BigDecimal DEFAULT_VIP_THRESHOLD = new BigDecimal("1000");
  private static final BigDecimal DEFAULT_BALANCE = new BigDecimal("10000");

  private final ATVClub billing;
  private final ExecutorService executor;

  public SubscriptionController(ATVClub billing, ExecutorService executor) {
    this.billing = billing;
    this.executor = executor;
  }

  public void registerRoutes(Javalin app) {
    app.get("/api/subscriptions", this::getAll);
    app.get("/api/subscriptions/vip", this::getVip);
    app.post("/api/subscriptions", this::create);
    app.post("/api/billing/pay", this::pay);
  }

  private void getAll(Context ctx) {
    respond(ctx, HttpStatus.OK,
        () -> billing.getAllRentals().stream().map(RentalResponse::from).toList());
  }

  private void getVip(Context ctx) {
    String min = ctx.queryParam("min");
    BigDecimal threshold = DEFAULT_VIP_THRESHOLD;
    if (min != null) {
      try {
        threshold = new BigDecimal(min);
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("Параметр min должен быть числом");
      }
    }
    BigDecimal vipThreshold = threshold;
    respond(ctx, HttpStatus.OK,
        () -> billing.findVipClients(vipThreshold).stream().map(RentalResponse::from).toList());
  }

  private void create(Context ctx) {
    CreateSubscriptionRequest request = ctx.bodyAsClass(CreateSubscriptionRequest.class);
    respond(ctx, HttpStatus.CREATED, () -> {
      ATV rental = toRental(request);
      String email = billing.registerRental(request.email(), request.phone(), rental);
      return Map.of("message", "Аренда зарегистрирована", "email", email);
    });
  }

  private void pay(Context ctx) {
    PaymentRequest request = ctx.bodyAsClass(PaymentRequest.class);
    if (request == null) {
      throw new IllegalArgumentException("Требуется JSON-объект с полем email");
    }
    respond(ctx, HttpStatus.OK, () -> {
      BigDecimal amount = billing.processPaymentByEmail(request.email());
      return Map.of("message", "Аренда оплачена", "amount", amount);
    });
  }

  private static ATV toRental(CreateSubscriptionRequest request) {
    if (request == null || request.type() == null) {
      throw new IllegalArgumentException("Требуется тип аренды USER или CORPORATE");
    }
    checkLength(request.ownerName(), "Имя владельца");
    BigDecimal balance = request.balance() == null ? DEFAULT_BALANCE : request.balance();
    int count = request.licensesCount() == null ? 1 : request.licensesCount();
    ATV rental = switch (request.type()) {
      case "USER" -> {
        if (count != 1) {
          throw new IllegalArgumentException("Для типа USER допустим один квадроцикл");
        }
        yield new UserATV(request.ownerName(), request.basePrice(), request.planName(), balance);
      }
      case "CORPORATE" -> {
        if (request.licensesCount() == null) {
          throw new IllegalArgumentException("Для типа CORPORATE требуется licensesCount");
        }
        yield new CorporateATV(request.ownerName(), request.basePrice(), request.planName(),
            balance, count);
      }
      default -> throw new IllegalArgumentException("Тип аренды должен быть USER или CORPORATE");
    };
    if (request.options() != null) {
      for (CreateSubscriptionRequest.Option option : request.options()) {
        if (option == null) {
          throw new IllegalArgumentException("Опция экипировки должна быть JSON-объектом");
        }
        checkLength(option.name(), "Название экипировки");
        rental.addGear(new ProtectiveGear(option.name(), option.hourlyPrice()), option.hours());
      }
    }
    return rental;
  }

  private static void checkLength(String value, String field) {
    if (value != null && value.strip().length() > 255) {
      throw new IllegalArgumentException(field + " превышает 255 символов");
    }
  }

  private <T> void respond(Context ctx, HttpStatus status, Callable<T> operation) {
    ctx.future(() -> CompletableFuture.supplyAsync(() -> {
      try {
        return operation.call();
      } catch (Exception e) {
        throw new CompletionException(e);
      }
    }, executor).thenAccept(result -> ctx.status(status).json(result)));
  }
}
