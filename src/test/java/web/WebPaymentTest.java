package web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import billing.ATVClub;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.Javalin;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import model.UserATV;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import repository.ATVRepository;

class WebPaymentTest {
  private static final String EMAIL = "rider@example.com";
  private final HttpClient client = HttpClient.newHttpClient();
  private final ObjectMapper json = new ObjectMapper();
  private String url;
  private ATVClub billing;
  private ExecutorService workers;
  private Javalin server;

  @BeforeEach
  void start() {
    url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    ATVRepository repository = new ATVRepository(url);
    repository.initDatabase();
    billing = new ATVClub(repository, (message, recipient) -> {}, (message, recipient) -> {});
    workers = Executors.newFixedThreadPool(2);
    server = SkyServiceWebApp.createApp(billing, workers).start("127.0.0.1", 0);
  }

  @AfterEach
  void stop() throws Exception {
    if (server != null) {
      server.stop();
    }
    if (workers != null) {
      workers.shutdownNow();
    }
    try (var connection = DriverManager.getConnection(url, "sa", "");
         var statement = connection.createStatement()) {
      statement.execute("SHUTDOWN");
    }
  }

  @Test
  void concurrentPaymentsDebitOnlyOnce() throws Exception {
    billing.registerRental(EMAIL, "+79990000001",
        new UserATV("Анна", new BigDecimal("850"), new BigDecimal("1000")));
    var request = request("/api/billing/pay").header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + EMAIL + "\"}")).build();

    var first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    var second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    CompletableFuture.allOf(first, second).join();

    var success = first.join().statusCode() == 200 ? first.join() : second.join();
    var rejected = first.join().statusCode() == 200 ? second.join() : first.join();
    assertEquals(200, success.statusCode());
    assertEquals(0, json.readTree(success.body()).get("amount").decimalValue()
        .compareTo(new BigDecimal("850")));
    assertEquals(400, rejected.statusCode());
    assertEquals("Аренда уже оплачена", json.readTree(rejected.body()).get("error").asText());
    assertEquals(0, billing.findRental(EMAIL).getBalance().compareTo(new BigDecimal("150")));
  }

  @Test
  void databaseFailureReturnsJson500() throws Exception {
    try (var connection = DriverManager.getConnection(url, "sa", "");
         var statement = connection.createStatement()) {
      statement.execute("DROP TABLE rentals CASCADE");
    }
    var response = client.send(request("/api/subscriptions").GET().build(),
        HttpResponse.BodyHandlers.ofString());

    assertEquals(500, response.statusCode());
    assertEquals("Внутренняя ошибка сервера", json.readTree(response.body()).get("error").asText());
  }

  @Test
  void incompleteJsonReturns400() throws Exception {
    var request = request("/api/subscriptions").header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString("{\"type\":")).build();
    var response = client.send(request, HttpResponse.BodyHandlers.ofString());

    assertEquals(400, response.statusCode());
    assertEquals("Некорректное тело JSON", json.readTree(response.body()).get("error").asText());
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
        .timeout(Duration.ofSeconds(5));
  }
}
