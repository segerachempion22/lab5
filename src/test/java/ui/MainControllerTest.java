package ui;

import billing.ATVClub;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.stage.Window;
import javax.imageio.ImageIO;
import model.ATV;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import repository.ATVRepository;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "ui.tests", matches = "true")
class MainControllerTest {
  private static final List<String> dialogs = new ArrayList<>();
  private static Parent root;
  private static Stage stage;
  private static ReportingController controller;
  private static int screenshotIndex;

  public static class ReportingController extends MainController {
    @Override
    protected void showAlert(Alert.AlertType type, String title, String message) {
      dialogs.add(type + " " + title + " " + message);
      Platform.runLater(() -> {
        List<Window> windows = List.copyOf(Window.getWindows());
        for (Window window : windows) {
          if (window != stage && window.isShowing() && window instanceof Stage dialog) {
            screenshot(window.getScene(), "dialog-" + (++screenshotIndex));
            dialog.close();
          }
        }
      });
      super.showAlert(type, title, message);
    }
  }

  @BeforeAll
  static void toolkit() throws Exception {
    CompletableFuture<Void> started = new CompletableFuture<>();
    Platform.startup(() -> {
      Platform.setImplicitExit(false);
      started.complete(null);
    });
    started.get(15, TimeUnit.SECONDS);
  }

  private static void screenshot(Scene scene, String name) {
    String directory = System.getProperty("ui.screens");
    if (directory == null) {
      return;
    }
    try {
      scene.getRoot().applyCss();
      scene.getRoot().layout();
      WritableImage image = scene.snapshot(null);
      BufferedImage output = new BufferedImage((int) image.getWidth(), (int) image.getHeight(), BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < output.getHeight(); y++) {
        for (int x = 0; x < output.getWidth(); x++) {
          output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        }
      }
      Path path = Path.of(directory, name + ".png");
      Files.createDirectories(path.getParent());
      ImageIO.write(output, "png", path.toFile());
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private void fx(Runnable action) throws Exception {
    CompletableFuture<Void> result = new CompletableFuture<>();
    Platform.runLater(() -> {
      try {
        action.run();
        result.complete(null);
      } catch (Throwable failure) {
        result.completeExceptionally(failure);
      }
    });
    result.get(40, TimeUnit.SECONDS);
  }

  private static void field(String id, String value) {
    ((TextField) root.lookup("#" + id)).setText(value);
  }

  @SuppressWarnings("unchecked")
  private static void combo(String id, String value) {
    ((ComboBox<String>) root.lookup("#" + id)).setValue(value);
  }

  @SuppressWarnings("unchecked")
  private static TableView<ATV> table() {
    return (TableView<ATV>) root.lookup("#subscriptionsTable");
  }

  private static void form(String email, String name, String price, String balance) {
    field("emailField", email);
    field("phoneField", "+79001234567");
    field("ownerField", name);
    field("priceField", price);
    field("balanceField", balance);
  }

  private static void open(ATVClub club) {
    try {
      FXMLLoader loader = new FXMLLoader(MainControllerTest.class.getResource("/view/main_view.fxml"));
      loader.setControllerFactory(type -> new ReportingController());
      root = loader.load();
      controller = loader.getController();
      stage = new Stage();
      stage.setScene(new Scene(root));
      stage.show();
      controller.setBilling(club);
      root.applyCss();
      root.layout();
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  @Test
  void fullOperatorWorkflowUpdatesTableAnalyticsAlertsAndPaidStatus() throws Exception {
    String url = "jdbc:h2:mem:ui" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    ATVRepository repository = new ATVRepository(url);
    repository.initDatabase();
    List<String> recipients = new ArrayList<>();
    ATVClub club = new ATVClub(repository, (msg, email) -> recipients.add(email),
        (msg, phone) -> recipients.add(phone));
    try {
      fx(() -> {
        open(club);
        assertEquals(9, table().getColumns().size());
        assertEquals(0, table().getItems().size());
        assertTrue(root.lookup("#licensesField").isDisabled());
        form("ivan@example.com", "Иван Григорьев", "1200", "5000");
        ((CheckBox) root.lookup("#helmetCheck")).setSelected(true);
        ((CheckBox) root.lookup("#glovesCheck")).setSelected(true);
        controller.handleRegister();
        assertEquals(1, table().getItems().size());
        assertEquals("", ((TextField) root.lookup("#emailField")).getText());
        form("club@example.com", "ООО КвадроТур", "1000", "10000");
        combo("typeCombo", "CORPORATE");
        combo("planCombo", "Спорт");
        assertFalse(root.lookup("#licensesField").isDisabled());
        field("licensesField", "2");
        ((CheckBox) root.lookup("#suitCheck")).setSelected(true);
        controller.handleRegister();
        assertEquals(2, table().getItems().size());
        assertTrue(((Label) root.lookup("#totalClientsLabel")).getText().contains("2"));
        assertTrue(((Label) root.lookup("#totalRevenueLabel")).getText().contains("4750.00"));
        screenshot(stage.getScene(), "01-clients");
        table().getSelectionModel().select(table().getItems().stream()
            .filter(rental -> rental.getEmail().equals("ivan@example.com")).findFirst().orElseThrow());
        controller.handlePay();
        assertTrue(dialogs.get(dialogs.size() - 1).contains("1350.00"));
        assertTrue(table().getItems().stream().filter(r -> r.getEmail().equals("ivan@example.com"))
            .findFirst().orElseThrow().isPaid());
        screenshot(stage.getScene(), "02-paid");
        controller.handlePay();
        assertTrue(dialogs.get(dialogs.size() - 1).contains("уже оплачена"));
        field("payEmailField", "missing@example.com");
        controller.handlePay();
        assertTrue(dialogs.get(dialogs.size() - 1).contains("не найдена"));
        form("bad", "Тест", "буквы", "1000");
        controller.handleRegister();
        assertTrue(dialogs.get(dialogs.size() - 1).startsWith("WARNING"));
        field("priceField", "-1");
        controller.handleRegister();
        assertTrue(dialogs.get(dialogs.size() - 1).contains("положительная цена"));
        field("priceField", "1000");
        controller.handleRegister();
        assertTrue(dialogs.get(dialogs.size() - 1).contains("Некорректный email"));
        field("emailField", "ivan@example.com");
        controller.handleRegister();
        assertTrue(dialogs.get(dialogs.size() - 1).contains("уже зарегистрирован"));
        assertEquals(2, table().getItems().size());
        stage.close();
        ATVRepository reloaded = new ATVRepository(url);
        reloaded.initDatabase();
        open(new ATVClub(reloaded, (m, r) -> {}, (m, r) -> {}));
        assertTrue(table().getItems().stream().anyMatch(ATV::isPaid));
        screenshot(stage.getScene(), "03-reopened");
        ATVRepository unavailable = new ATVRepository("jdbc:h2:mem:missingSchema" + UUID.randomUUID());
        controller.setBilling(new ATVClub(unavailable, (m, r) -> {}, (m, r) -> {}));
        assertTrue(dialogs.get(dialogs.size() - 1).startsWith("ERROR"));
        assertTrue(dialogs.get(dialogs.size() - 1).contains("прочитать"));
      });
      assertEquals(2, recipients.size());
      assertEquals(0, new BigDecimal("3650").compareTo(repository.findByEmail("ivan@example.com").getBalance()));
    } finally {
      fx(() -> {
        if (stage != null) stage.close();
      });
    }
  }
}
