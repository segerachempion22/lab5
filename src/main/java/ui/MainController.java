package ui;

import billing.ATVClub;
import exception.DuplicateSubscriptionException;
import exception.InsufficientFundsException;
import exception.PromoCodeExpiredException;
import exception.SubscriptionNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.stream.Collectors;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import model.ATV;
import model.CorporateATV;
import model.ProtectiveGear;
import model.UserATV;

public class MainController {
  @FXML private TableView<ATV> subscriptionsTable;
  @FXML private TableColumn<ATV, Void> indexCol;
  @FXML private TableColumn<ATV, String> emailCol;
  @FXML private TableColumn<ATV, String> phoneCol;
  @FXML private TableColumn<ATV, String> ownerCol;
  @FXML private TableColumn<ATV, String> typeCol;
  @FXML private TableColumn<ATV, String> planCol;
  @FXML private TableColumn<ATV, String> priceCol;
  @FXML private TableColumn<ATV, String> optionsCol;
  @FXML private TableColumn<ATV, String> statusCol;
  @FXML private TextField payEmailField;
  @FXML private TextField emailField;
  @FXML private TextField phoneField;
  @FXML private TextField ownerField;
  @FXML private TextField priceField;
  @FXML private TextField balanceField;
  @FXML private TextField licensesField;
  @FXML private ComboBox<String> typeCombo;
  @FXML private ComboBox<String> planCombo;
  @FXML private CheckBox helmetCheck;
  @FXML private CheckBox suitCheck;
  @FXML private CheckBox glovesCheck;
  @FXML private Label totalClientsLabel;
  @FXML private Label totalRevenueLabel;

  private ATVClub billing;
  private final ObservableList<ATV> tableData = FXCollections.observableArrayList();

  @FXML
  public void initialize() {
    typeCombo.setItems(FXCollections.observableArrayList("USER", "CORPORATE"));
    typeCombo.setValue("USER");
    planCombo.setItems(FXCollections.observableArrayList("Стандарт", "Спорт", "Monster-Track"));
    planCombo.setValue("Стандарт");
    typeCombo.valueProperty().addListener((observable, previous, current) -> {
      boolean corporate = "CORPORATE".equals(current);
      licensesField.setDisable(!corporate);
      if (!corporate) {
        licensesField.setText("1");
      }
    });
    subscriptionsTable.getSelectionModel().selectedItemProperty()
        .addListener((observable, previous, current) -> {
          if (current != null) {
            payEmailField.setText(current.getEmail());
          }
        });
    indexCol.setCellFactory(column -> new TableCell<>() {
      @Override
      protected void updateItem(Void value, boolean empty) {
        super.updateItem(value, empty);
        setText(empty ? null : Integer.toString(getIndex() + 1));
      }
    });
    emailCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getEmail()));
    phoneCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getPhone()));
    ownerCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getOwner()));
    typeCol.setCellValueFactory(cell -> new SimpleStringProperty(
        cell.getValue() instanceof CorporateATV ? "Корпоративная" : "Личная"));
    planCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getTariff()));
    priceCol.setCellValueFactory(cell -> new SimpleStringProperty(priceText(cell.getValue())));
    optionsCol.setCellValueFactory(cell -> new SimpleStringProperty(optionsText(cell.getValue())));
    statusCol.setCellValueFactory(cell -> new SimpleStringProperty(
        cell.getValue().isPaid() ? "Оплачено" : "Не оплачено"));
    statusCol.setCellFactory(column -> new TableCell<>() {
      @Override
      protected void updateItem(String value, boolean empty) {
        super.updateItem(value, empty);
        setText(empty ? null : value);
        setStyle(empty || value == null ? "" : "-fx-text-fill: "
            + ("Оплачено".equals(value) ? "#237043; -fx-font-weight: bold;" : "#b33535;"));
      }
    });
    subscriptionsTable.setItems(tableData);
    subscriptionsTable.setPlaceholder(new Label("Клиентов пока нет. Зарегистрируйте первую аренду."));
  }

  public void setBilling(ATVClub billing) {
    this.billing = billing;
    handleRefresh();
  }

  @FXML
  public void handleRefresh() {
    try {
      refreshData();
    } catch (RuntimeException e) {
      showAlert(Alert.AlertType.ERROR, "Ошибка загрузки", message(e));
    }
  }

  @FXML
  public void handleRegister() {
    try {
      BigDecimal price = decimal(priceField.getText());
      BigDecimal balance = decimal(balanceField.getText());
      String owner = ownerField.getText().strip();
      String tariff = planCombo.getValue();
      ATV rental = "CORPORATE".equals(typeCombo.getValue())
          ? new CorporateATV(owner, price, tariff, balance,
              Integer.parseInt(licensesField.getText().strip()))
          : new UserATV(owner, price, tariff, balance);
      if (helmetCheck.isSelected()) {
        rental.addGear(new ProtectiveGear("Шлем", new BigDecimal("100")));
      }
      if (suitCheck.isSelected()) {
        rental.addGear(new ProtectiveGear("Защитный костюм", new BigDecimal("200")));
      }
      if (glovesCheck.isSelected()) {
        rental.addGear(new ProtectiveGear("Перчатки", new BigDecimal("50")));
      }
      String email = emailField.getText().strip();
      billing.registerRental(email, phoneField.getText().strip(), rental);
      clearForm();
      refreshAfterSuccess();
      showAlert(Alert.AlertType.INFORMATION, "Регистрация завершена", "Аренда для " + email + " сохранена.");
    } catch (NumberFormatException e) {
      showAlert(Alert.AlertType.WARNING, "Ошибка ввода", "Введите числа в поля цены, баланса и количества квадроциклов.");
    } catch (DuplicateSubscriptionException | RuntimeException e) {
      showAlert(Alert.AlertType.ERROR, "Ошибка регистрации", message(e));
    }
  }

  @FXML
  public void handlePay() {
    try {
      String email = payEmailField.getText().strip();
      if (email.isEmpty()) {
        ATV selected = subscriptionsTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
          showAlert(Alert.AlertType.WARNING, "Клиент не выбран", "Выберите строку в таблице или введите email для оплаты.");
          return;
        }
        email = selected.getEmail();
      }
      BigDecimal price = billing.findRental(email).calculateBillingPrice();
      billing.processPaymentByEmail(email);
      refreshAfterSuccess();
      showAlert(Alert.AlertType.INFORMATION, "Оплата проведена",
          "Списано " + money(price) + " руб.\nПодтверждения отправлены по email и SMS.");
    } catch (SubscriptionNotFoundException | PromoCodeExpiredException | InsufficientFundsException
        | RuntimeException e) {
      showAlert(Alert.AlertType.ERROR, "Ошибка оплаты", message(e));
    }
  }

  private void refreshAfterSuccess() {
    try {
      refreshData();
    } catch (RuntimeException e) {
      showAlert(Alert.AlertType.WARNING, "Данные сохранены",
          "Операция выполнена, но обновить таблицу не удалось. Нажмите «Обновить».\n" + message(e));
    }
  }

  private void refreshData() {
    if (billing == null) {
      return;
    }
    List<ATV> rentals = billing.getAllRentals();
    String count = "Активных клиентов: " + billing.getRegisteredCount();
    String forecast;
    try {
      forecast = "Прогнозируемая выручка: " + money(billing.calculateTotalRevenue()) + " руб.";
    } catch (IllegalStateException e) {
      forecast = "Прогноз недоступен: проверьте сроки промокодов";
    }
    tableData.setAll(rentals);
    totalClientsLabel.setText(count);
    totalRevenueLabel.setText(forecast);
  }

  private void clearForm() {
    emailField.clear();
    phoneField.clear();
    ownerField.clear();
    priceField.clear();
    balanceField.setText("10000");
    licensesField.setText("1");
    typeCombo.setValue("USER");
    planCombo.setValue("Стандарт");
    helmetCheck.setSelected(false);
    suitCheck.setSelected(false);
    glovesCheck.setSelected(false);
  }

  private BigDecimal decimal(String value) {
    return new BigDecimal(value.strip().replace(',', '.'));
  }

  private String priceText(ATV rental) {
    try {
      return money(rental.calculateBillingPrice());
    } catch (PromoCodeExpiredException e) {
      return "Промокод истёк";
    }
  }

  private String optionsText(ATV rental) {
    String options = rental.getAppliedGear().stream()
        .map(item -> item.gear().getName() + " (" + item.hours() + " ч.)")
        .collect(Collectors.joining(", "));
    return options.isEmpty() ? "—" : options;
  }

  private String money(BigDecimal value) {
    return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  private String message(Exception error) {
    return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
  }

  protected void showAlert(Alert.AlertType type, String title, String message) {
    Alert alert = new Alert(type);
    if (subscriptionsTable.getScene() != null) {
      alert.initOwner(subscriptionsTable.getScene().getWindow());
    }
    alert.setTitle(title);
    alert.setHeaderText(null);
    alert.setContentText(message);
    alert.showAndWait();
  }
}
