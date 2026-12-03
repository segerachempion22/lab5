import billing.ATVClub;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import repository.ATVRepository;
import servise.impl.EmailNotification;
import servise.impl.SmsNotification;
import ui.MainController;

public final class ATVClubApp extends Application {
  private ATVClub billing;
  private Exception initializationFailure;

  @Override
  public void init() {
    try {
      String url = System.getProperty("atv.db.url", "jdbc:h2:./data/atv_club");
      ATVRepository repository = new ATVRepository(url);
      repository.initDatabase();
      billing = new ATVClub(repository, new EmailNotification(), new SmsNotification());
    } catch (Exception e) {
      initializationFailure = e;
    }
  }

  @Override
  public void start(Stage stage) {
    if (initializationFailure != null) {
      showStartupError(initializationFailure);
      return;
    }
    try {
      FXMLLoader loader = new FXMLLoader(getClass().getResource("/view/main_view.fxml"));
      Parent root = loader.load();
      MainController controller = loader.getController();
      stage.setTitle("Прокат квадроциклов — Панель оператора");
      stage.setScene(new Scene(root));
      stage.setMinWidth(1040);
      stage.setMinHeight(650);
      stage.show();
      controller.setBilling(billing);
    } catch (Exception e) {
      showStartupError(e);
    }
  }

  private void showStartupError(Exception failure) {
    Alert alert = new Alert(Alert.AlertType.ERROR);
    alert.setTitle("Ошибка запуска");
    alert.setHeaderText("Не удалось открыть приложение");
    alert.setContentText(failure.getMessage() == null
        ? failure.getClass().getSimpleName() : failure.getMessage());
    alert.showAndWait();
  }

  public static void main(String[] args) {
    launch(args);
  }
}
