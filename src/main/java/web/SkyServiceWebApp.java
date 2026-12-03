package web;

import billing.ATVClub;
import com.fasterxml.jackson.core.exc.StreamReadException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import exception.DataAccessException;
import exception.DuplicateSubscriptionException;
import exception.InsufficientFundsException;
import exception.InvalidEmailException;
import exception.InvalidSubscriptionException;
import exception.PromoCodeExpiredException;
import exception.SubscriptionNotFoundException;
import io.javalin.Javalin;
import io.javalin.http.BadRequestResponse;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import io.javalin.json.JavalinJackson;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.ATVRepository;
import servise.impl.EmailNotification;
import servise.impl.SmsNotification;

public final class SkyServiceWebApp {
  private static final Logger LOG = LoggerFactory.getLogger(SkyServiceWebApp.class);
  private static final int WORKERS = 4;
  private static final int QUEUE_CAPACITY = 128;

  private SkyServiceWebApp() {}

  public static void main(String[] args) {
    String url = System.getProperty("atv.db.url", "jdbc:h2:./data/atv_club");
    int port = Integer.parseInt(System.getProperty("atv.port", "8080"));
    ATVRepository repository = new ATVRepository(url);
    repository.initDatabase();
    ATVClub billing = new ATVClub(repository, new EmailNotification(), new SmsNotification());
    ExecutorService executor = new ThreadPoolExecutor(WORKERS, WORKERS, 0,
        TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(QUEUE_CAPACITY));
    Javalin app = createApp(billing, executor);
    app.events(events -> events.serverStopped(executor::shutdown));
    Runtime.getRuntime().addShutdownHook(new Thread(app::stop, "atv-server-shutdown"));
    try {
      app.start(port);
    } catch (RuntimeException e) {
      executor.shutdownNow();
      throw e;
    }
  }

  static Javalin createApp(ATVClub billing, ExecutorService executor) {
    JsonMapper mapper = JsonMapper.builder()
        .addModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();
    Javalin app = Javalin.create(config -> config.jsonMapper(new JavalinJackson(mapper, false)));
    registerExceptionHandlers(app);
    new SubscriptionController(billing, executor).registerRoutes(app);
    return app;
  }

  private static void registerExceptionHandlers(Javalin app) {
    app.exception(BadRequestResponse.class,
        (error, ctx) -> error(ctx, HttpStatus.BAD_REQUEST, "Некорректное тело JSON"));
    app.exception(StreamReadException.class,
        (error, ctx) -> error(ctx, HttpStatus.BAD_REQUEST, "Некорректное тело JSON"));
    app.exception(MismatchedInputException.class,
        (error, ctx) -> error(ctx, HttpStatus.BAD_REQUEST, "Некорректное тело JSON"));
    app.exception(InvalidSubscriptionException.class, SkyServiceWebApp::badRequest);
    app.exception(InvalidEmailException.class, SkyServiceWebApp::badRequest);
    app.exception(IllegalArgumentException.class, SkyServiceWebApp::badRequest);
    app.exception(DuplicateSubscriptionException.class, SkyServiceWebApp::badRequest);
    app.exception(InsufficientFundsException.class, SkyServiceWebApp::badRequest);
    app.exception(PromoCodeExpiredException.class, SkyServiceWebApp::badRequest);
    app.exception(SubscriptionNotFoundException.class,
        (error, ctx) -> error(ctx, HttpStatus.NOT_FOUND, error.getMessage()));
    app.exception(DataAccessException.class, SkyServiceWebApp::serverError);
    app.exception(Exception.class, SkyServiceWebApp::serverError);
  }

  private static void badRequest(Exception error, Context ctx) {
    error(ctx, HttpStatus.BAD_REQUEST, error.getMessage());
  }

  private static void serverError(Exception error, Context ctx) {
    LOG.error("Ошибка при обработке {} {}", ctx.method(), ctx.path(), error);
    error(ctx, HttpStatus.INTERNAL_SERVER_ERROR, "Внутренняя ошибка сервера");
  }

  private static void error(Context ctx, HttpStatus status, String message) {
    ctx.status(status).json(Map.of("error", message == null ? status.getMessage() : message));
  }
}
