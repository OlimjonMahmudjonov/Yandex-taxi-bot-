package uzonlinecourseproject.projectfor.telegramBot;

import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Location;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import uzonlinecourseproject.projectfor.driver.Order;
import uzonlinecourseproject.projectfor.driver.Review;
import uzonlinecourseproject.projectfor.enums.Payments;
import uzonlinecourseproject.projectfor.enums.Roles;
import uzonlinecourseproject.projectfor.enums.Tariff;
import uzonlinecourseproject.projectfor.repository.DriverRepository;
import uzonlinecourseproject.projectfor.repository.OrderRepository;
import uzonlinecourseproject.projectfor.repository.ReviewRepository;
import uzonlinecourseproject.projectfor.repository.UserRepository;
import uzonlinecourseproject.projectfor.user.Driver;
import uzonlinecourseproject.projectfor.user.User;

import java.time.LocalDateTime;
import java.util.*;

@Component
@RequiredArgsConstructor
public class YandexBot extends TelegramLongPollingBot {

    ///  Repositories to database connection
    private final UserRepository userRepository;
    private final DriverRepository driverRepository;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;


    ///  Users for remember to state
    private final Map<Long, TelegramStatus> userState = new HashMap<>();

    ///  template memory  this is Long = chatId ( String = "firstName , lastName" , String = "Ali" , "vali")
    private final Map<Long, Map<String, String>> tempRegistrationData = new HashMap<>();

    ///  template memory book state  this is Long = chatId ( String = "firstLocation" , "WhoGoes" , String = "location" , "Ali")
    private final Map<Long, Map<String, String>> tempOrderData = new HashMap<>();

    ///  template memory Location state Long = chatId , Location = coordinate
    private final Map<Long, Location> firstLocationMap = new HashMap<>();
    private final Map<Long, Location> secondLocationMap = new HashMap<>();

    ///  template memory Location state Long = chatId , String (traffic = "Child " , "economy");
    private final Map<Long, String> selectedTariffMap = new HashMap<>();

    @Override
    public void onUpdateReceived(Update update) { ///  Update connection  Telegram  server and date update
        if (update.hasCallbackQuery()) {
            try {
                handleCallbackQuery(update);
            } catch (TelegramApiException e) {
                throw new RuntimeException(e);
            }
        } else if (update.getMessage().hasLocation()) {
            try {
                handleLocation(update);
            } catch (TelegramApiException e) {
                throw new RuntimeException(e);
            }
        } else if (update.hasMessage() && update.getMessage().hasText()) {
            try {
                handleTextMessage(update);
            } catch (TelegramApiException e) {
                throw new RuntimeException(e);
            }
        }
    }


    ///  update send call back query
    private void handleCallbackQuery(Update update) throws TelegramApiException {
        String callbackQuery = update.getCallbackQuery().getData();
        Long chatId = update.getCallbackQuery().getMessage().getChatId();

        if (callbackQuery.startsWith("traffic_set_")) {
            String tariff = callbackQuery.replace("traffic_set_", "");
            selectedTariffMap.put(chatId, tariff);
            userState.put(chatId, TelegramStatus.AWAITING_TARIFF_SELECTION);
            if (firstLocationMap.containsKey(chatId) && secondLocationMap.containsKey(chatId)) {
                processOrderPricing(chatId);
            } else {
                sendMessages(chatId, " Please enter the locations completely first. \uD83D\uDCCD\n");
                sendLocationRequest(chatId, "\uD83D\uDCCD Send your starting location:\n");
            }
        } else if (callbackQuery.equals("change_role")) {
            startRegistration(chatId);
        } else if (callbackQuery.equals("my_profile")) {
            showUserProfile(chatId);
        } else if (callbackQuery.equals("book_set")) {
            sendMessages(chatId, "\uD83D\uDC64 Who will go? (Name or details)\n");
            userState.put(chatId, TelegramStatus.AWAITING_WHO_GOES);
        } else if (callbackQuery.equals("confirm_order")) {
            completeOrder(chatId);
        } else if (callbackQuery.equals("my_orders")) {
            displayOrders(chatId);
        } else if (callbackQuery.equals("new_orders")) {
            showNewOrders(chatId);
        } else if (callbackQuery.equals("my_review")) {
            Driver driver = getDriverByChatId(chatId);
            if (driver != null) {
                showReviewComment(chatId, driver.getId());
            } else {
                sendMessages(chatId, " You are not registered as a driver. \uD83D\uDE96");
            }
        } else if (callbackQuery.startsWith("accept_order_")) {
            Long orderId = Long.parseLong(callbackQuery.replace("accept_order_", ""));
            acceptOrder(chatId, orderId);
        } else if (callbackQuery.startsWith("finish_order_")) {
            Long orderId = Long.parseLong(callbackQuery.replace("finish_order_", ""));
            finishOrder(chatId, orderId);
        } else if (callbackQuery.startsWith("cancel_order_")) {
            Long orderId = Long.parseLong(callbackQuery.replace("cancel_order_", ""));
            cancelOrder(chatId, orderId);
        }
    }

    ///  Location : first Location date and second location date  Location Class to
    private void handleLocation(Update update) throws TelegramApiException {
        Location location = update.getMessage().getLocation(); /// location (longitude and latitude) this is coordinated
        Long chatId = update.getMessage().getChatId();

        if (!firstLocationMap.containsKey(chatId)) {
            firstLocationMap.put(chatId, location);
            sendLocationRequest(chatId, "  \uD83D\uDCCD  Now send the location of your destination.");
        } else {
            secondLocationMap.put(chatId, location);
            showTrafficMenu(chatId);
        }
    }

    ///  step by step enum
    private void handleTextMessage(Update update) throws TelegramApiException {
        Long chatId = update.getMessage().getChatId();
        String messageText = update.getMessage().getText();
        TelegramStatus currentState = userState.getOrDefault(chatId, TelegramStatus.STARTED);

        switch (currentState) {
            case STARTED -> handleStartedState(chatId, messageText);
            case AWAITING_REGISTRATION_TYPE ->
                    handleRegistrationType(chatId, messageText, update.getMessage().getFrom().getUserName());
            case AWAITING_FIRSTNAME -> handleFirstName(chatId, messageText);
            case AWAITING_LASTNAME -> handleLastName(chatId, messageText);
            case AWAITING_PHONE_CHECK -> handlePhoneNumber(chatId, messageText);
            case AWAITING_DRIVER_LICENSE -> handleDriverCarLicense(chatId, messageText);
            case AWAITING_DRIVER_CAR_NUMBER -> handleDriverCarNumber(chatId, messageText);
            case AWAITING_DRIVER_CAR_MODEL -> handleDriverCarModel(chatId, messageText);
            case AWAITING_DRIVER_CAR_BRAND -> handleDriverCarBrand(chatId, messageText);
            case AWAITING_DRIVER_CAR_COLOR -> handleDriverCarColor(chatId, messageText);
            case SELECT_ORDERS -> handleOrderSelection(chatId, messageText);
            case AWAITING_REVIEW_RATING -> handleReview(chatId, messageText);
            case AWAITING_REVIEW_COMMENT -> handleReviewComment(chatId, messageText);
            case AWAITING_WHO_GOES -> handleWhoGoes(chatId, messageText);
            default -> {
                sendMessages(chatId, "❓ Unknown status. ▶\uFE0F Press /start.\n");
                userState.put(chatId, TelegramStatus.STARTED);
            }
        }

    }

    @SneakyThrows
    /// traffic  price choose traffic
    private void processOrderPricing(Long chatId) {
        Location first = firstLocationMap.get(chatId);
        Location second = secondLocationMap.get(chatId);
        String tariff = selectedTariffMap.get(chatId);

        if (first == null || second == null || tariff == null) {
            sendMessages(chatId, "❌  Locations or fare are incomplete. 🔄 Restart the process: /send_location");
            return;
        }

        ///  coordinate get
        String startAddress = getAddress(first.getLatitude(), first.getLongitude());
        String endAddress = getAddress(second.getLatitude(), second.getLongitude());

        ///  call helper method [calculateDistance]
        double distance = calculateDistance(
                first.getLatitude(), first.getLongitude(),
                second.getLatitude(), second.getLongitude()
        );

        int pricePerKm = switch (tariff) {
            case "COMFORT" -> 9000;
            case "COMFORT_PLUS" -> 12000;
            case "BUSINESS" -> 16000;
            case "PREMIER" -> 18000;
            case "CHILD" -> 8000;
            case "EXPRESS" -> 11000;
            default -> 7000;
        };

        double totalPrice = distance * pricePerKm;
        sendMessages(chatId,
                "Your selected fare: \uD83D\uDCB3 " + tariff + "\n" +
                        "\uD83D\uDCCD Starting location: " + startAddress + "\n" +
                        "\uD83D\uDCCD Destination: " + endAddress + "\n" +
                        "📏 Destination: " + String.format("%.2f", distance) + " km\n" +
                        "💰 Fare : " + (int) totalPrice + " so‘m\n\n" +
                        "✔️ To confirm the order, press the button below:");

        SendMessage confirmMessage = new SendMessage();
        confirmMessage.setChatId(chatId);
        confirmMessage.setText("✔️ Confirm order ");

        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        List<InlineKeyboardButton> row = new ArrayList<>();

        InlineKeyboardButton confirmButton = new InlineKeyboardButton();
        confirmButton.setText("\uD83D\uDC4D Confirm ");
        confirmButton.setCallbackData("confirm_order");
        row.add(confirmButton);

        rows.add(row);
        markup.setKeyboard(rows);
        confirmMessage.setReplyMarkup(markup);

        execute(confirmMessage);
    }

    ///  learning method :
    private void handleWhoGoes(Long chatId, String messageText) throws TelegramApiException {
        Map<String, String> data = tempOrderData.computeIfAbsent(chatId, k -> new HashMap<>());
        data.put(" \uD83D\uDEB6  whoGoes", messageText);
        firstLocationMap.remove(chatId);
        secondLocationMap.remove(chatId);
        selectedTariffMap.remove(chatId);
        sendLocationRequest(chatId, " \uD83D\uDCCD   Send your starting location.");
        userState.put(chatId, TelegramStatus.STARTED);
    }

    private double calculateDistance(Double lat1, Double lon1, Double lat2, Double lon2) { //TODO  learning km ?
        final int EARTH_RADIUS_KM = 6371;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);

        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);

        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }

    ///  if or else command  [ ,start , registration ]
    private void handleStartedState(Long chatId, String messageText) throws TelegramApiException {
        if (messageText.equals("/start")) {
            handleStartCommand(chatId);
        } else if (messageText.equals("/registration")) {
            startRegistration(chatId);
        } else if (messageText.equals("/orders") && isRegistered(chatId)) {
            displayOrders(chatId);
            userState.put(chatId, TelegramStatus.SELECT_ORDERS);
        } else if (messageText.equals("/my_profile") && isRegistered(chatId)) {
            showUserProfile(chatId);
        } else if (messageText.equals("/send_location") && isRegistered(chatId)) {
            firstLocationMap.remove(chatId);
            secondLocationMap.remove(chatId);
            selectedTariffMap.remove(chatId);
            sendLocationRequest(chatId, "\uD83D\uDCCD Please send your starting location:\n");
        } else {
            sendMessages(chatId, "\uD83D\uDCCC Please register first: /registration\n");
        }
    }

    ///  learning method start
    private void handleStartCommand(Long chatId) {
        if (userRepository.findByUserTelChatId(chatId).isPresent() || driverRepository.findByDriverTelChatId(chatId).isPresent()) {
            sendMessages(chatId, "\uD83D\uDD90  Welcome to Yandex Bot....!  You are already registered.\n");
            showMenu(chatId);
        } else {
            sendMessages(chatId, "\uD83D\uDD90   Welcome to Yandex Bot....!  Please register: \n  \uD83D\uDCEE    /registration  \n");
        }
    }

    /// learning method registration
    private void startRegistration(Long chatId) {
        Optional<User> userOpt = userRepository.findByUserTelChatId(chatId);
        userOpt.ifPresent(userRepository::delete);

        Optional<Driver> driverOpt = driverRepository.findByDriverTelChatId(chatId);
        driverOpt.ifPresent(driverRepository::delete);

        sendMessages(chatId, """
                👤Select the type of registration:
                
                1.\uD83D\uDC71\u200D♂️   Passenger
                
                2.\uD83E\uDDD1\u200D✈️  Driver
                \s""");
        userState.put(chatId, TelegramStatus.AWAITING_REGISTRATION_TYPE);
    }

    ///  learning method
    private void handleRegistrationType(Long chatId, String messageText, String username) {
        if (!tempRegistrationData.containsKey(chatId)) {
            tempRegistrationData.put(chatId, new HashMap<>());
        }
        if (messageText.equals("1")) {
            tempRegistrationData.get(chatId).put("role", Roles.PASSENGER.toString());
            sendMessages(chatId, "Enter the first name:\n");
            userState.put(chatId, TelegramStatus.AWAITING_FIRSTNAME);

        } else if (messageText.equals("2")) {
            tempRegistrationData.get(chatId).put("role", Roles.DRIVER.toString());
            sendMessages(chatId, "Enter the first name:\n");
            userState.put(chatId, TelegramStatus.AWAITING_FIRSTNAME);
        } else {
            sendMessages(chatId, "Please, 1 or 2 choose the role: \n");
        }
    }

    private void handleFirstName(Long chatId, String messageText) {
        ///  Map<Long chatId Map<String = first name  , String = messageText >>
        tempRegistrationData.get(chatId).put("firstName", messageText);
        sendMessages(chatId, " Enter the last name:\n");
        userState.put(chatId, TelegramStatus.AWAITING_LASTNAME);
    }

    ///  first name after last name method data update
    private void handleLastName(Long chatId, String messageText) {
        tempRegistrationData.get(chatId).put("lastName", messageText);
        sendMessages(chatId, "Enter the Your Phone Number : example [+998] xx xxx xx xx:");
        userState.put(chatId, TelegramStatus.AWAITING_PHONE_CHECK);
    }

    private void handlePhoneNumber(Long chatId, String messageText) {
        String phoneNumber = "+998" + messageText;
        if (phoneNumber.length() != 13) {
            sendMessages(chatId, "Please, Enter Your Phone Number for  example [+998] xx xxx xx xx");
            return;
        }
        tempRegistrationData.get(chatId).put("phoneNumber", phoneNumber);
        String role = tempRegistrationData.get(chatId).get("role");
        ///  ask role equals driver
        if (role.equals(Roles.DRIVER.toString())) {
            sendMessages(chatId, "Enter your driver’s license number: \n");
            userState.put(chatId, TelegramStatus.AWAITING_DRIVER_LICENSE);
        } else {
            if (userRepository.findByUserTelChatId(chatId).isPresent()) {
                sendMessages(chatId, "You are already registered as a passenger.\n");
                userState.put(chatId, TelegramStatus.STARTED);
                tempRegistrationData.remove(chatId);
                return;
            }
            ///  create User Information
            User user = new User();
            user.setFirstName(tempRegistrationData.get(chatId).get("firstName"));
            user.setLastName(tempRegistrationData.get(chatId).get("lastName"));
            user.setPhoneNumber(phoneNumber);
            user.setUserTelChatId(chatId);
            // user.setUserTelUserName(tempRegistrationData.get(chatId).get("userTelUserName"));
            user.setRole(Roles.PASSENGER);
            user.setCreatedAt(LocalDateTime.now());
            userRepository.save(user);
            sendMessages(chatId, " \n ✅ Registration completed successfully!\n ");
            userState.put(chatId, TelegramStatus.STARTED);
            tempRegistrationData.remove(chatId);
            showMenu(chatId);
        }
    }

    ///  driver license set
    private void handleDriverCarLicense(Long chatId, String messageText) {
        tempRegistrationData.get(chatId).put("driverLicense", messageText);
        sendMessages(chatId, "Enter your car number:\n");
        userState.put(chatId, TelegramStatus.AWAITING_DRIVER_CAR_NUMBER);
    }

    ///  driver car ` s number set
    private void handleDriverCarNumber(Long chatId, String messageText) {
        tempRegistrationData.get(chatId).put("carNumber", messageText);
        sendMessages(chatId, "Enter your car model: \n");
        userState.put(chatId, TelegramStatus.AWAITING_DRIVER_CAR_MODEL);
    }

    ///  driver car`s model
    private void handleDriverCarModel(Long chatId, String messageText) {
        tempRegistrationData.get(chatId).put("carModel", messageText);
        sendMessages(chatId, "Enter your car brand:\n");
        userState.put(chatId, TelegramStatus.AWAITING_DRIVER_CAR_BRAND);
    }

    ///  diver car`s brand set
    private void handleDriverCarBrand(Long chatId, String messageText) {
        tempRegistrationData.get(chatId).put("carBrand", messageText);
        sendMessages(chatId, "Enter your car color :\n");
        userState.put(chatId, TelegramStatus.AWAITING_DRIVER_CAR_COLOR);
    }

    /// driver ask registration
    private void handleDriverCarColor(Long chatId, String messageText) {
        tempRegistrationData.get(chatId).put("carColor", messageText);
        if (driverRepository.findByDriverTelChatId(chatId).isPresent()) {
            sendMessages(chatId, "You are already registered as a driver.\n ");
            userState.put(chatId, TelegramStatus.STARTED);
            tempRegistrationData.remove(chatId);
            return;
        }
        ///  create driver User
        Driver driver = new Driver();
        driver.setFirstName(tempRegistrationData.get(chatId).get("firstName"));
        driver.setLastName(tempRegistrationData.get(chatId).get("lastName"));
        driver.setPhoneNumber(tempRegistrationData.get(chatId).get("phoneNumber"));
        driver.setDriverTelChatId(chatId);
        driver.setLicense(tempRegistrationData.get(chatId).get("driverLicense"));
        driver.setCarNumber(tempRegistrationData.get(chatId).get("carNumber"));
        driver.setModel(tempRegistrationData.get(chatId).get("carModel"));
        driver.setBrand(tempRegistrationData.get(chatId).get("carBrand"));
        driver.setColor(tempRegistrationData.get(chatId).get("carColor"));
        driver.setCreateAt(LocalDateTime.now());
        driverRepository.save(driver);

        sendMessages(chatId, "✅ Successfully registered as a driver! \n ");
        userState.put(chatId, TelegramStatus.STARTED);
        tempRegistrationData.remove(chatId);
        showMenu(chatId);
    }

    private void handleOrderSelection(Long chatId, String messageText) {
        sendMessages(chatId, "Order selection has not been implemented yet.\n");
    }

    ///  this is method review  writer and send
    private void requestReview(Long chatId, Long driverId) {
        if (!tempRegistrationData.containsKey(chatId)) {
            tempRegistrationData.put(chatId, new HashMap<>());
        }
        tempRegistrationData.get(chatId).put("review_driverId", driverId.toString());
        sendMessages(chatId, "⭐ Please rate the driver [1-5]:\n");
        userState.put(chatId, TelegramStatus.AWAITING_REVIEW_RATING);
    }

    ///  review check rating [1, 5 ]
    private void handleReview(Long chatId, String messageText) {
        try {
            int rating = Integer.parseInt(messageText);
            if (rating < 1 || rating > 5) {
                sendMessages(chatId, "Please enter a rating from 1 to 5. \n");
                return;
            }
            /// set  comment writer
            tempRegistrationData.get(chatId).put("review_rating", String.valueOf(rating));
            sendMessages(chatId, "Leave a comment: \n");
            userState.put(chatId, TelegramStatus.AWAITING_REVIEW_COMMENT);
        } catch (NumberFormatException e) {
            sendMessages(chatId, "Please enter numbers only (1-5).\n");
        }
    }

    /// sen rating and comment  driver
    private void handleReviewComment(Long chatId, String messageText) {
        String driverIdStr = tempRegistrationData.get(chatId).get("review_driverId");
        String ratingStr = tempRegistrationData.get(chatId).get("review_rating");

        if (driverIdStr == null || ratingStr == null) {
            sendMessages(chatId, "An error occurred. Please try again.\n");
            userState.put(chatId, TelegramStatus.STARTED);
            tempRegistrationData.remove(chatId);
            return;
        }

        /// rating and comment set
        Long driverId = Long.parseLong(driverIdStr);
        int rating = Integer.parseInt(ratingStr);

        Review review = new Review();
        review.setDriver(driverRepository.findById(driverId).orElseThrow());
        review.setRating(rating);
        review.setComment(messageText);
        review.setCreatedAt(LocalDateTime.now());
        reviewRepository.save(review);

        sendMessages(chatId, "✅ Your review has been saved! \n");
        userState.put(chatId, TelegramStatus.STARTED);
        tempRegistrationData.remove(chatId);
        showMenu(chatId);
    }

    /// show  review  for driver
    private void showReviewComment(Long chatId, Long driverId) {
        List<Review> reviews = reviewRepository.findByDriverId(driverId);
        if (reviews.isEmpty()) {
            sendMessages(chatId, "\uD83D\uDCED No reviews yet! \uD83C\uDF1F ");
            return;
        }
        StringBuilder sb = new StringBuilder(" \uD83D\uDCCB  Reviews about you:\n ");
        for (Review r : reviews) {
            sb.append("============================ \n \n ")
                    .append("⭐ ").append(r.getRating()).append("\n")
                    .append("✍ ").append(r.getComment()).append("\n")
                    .append("📅 ").append(r.getCreatedAt()).append("\n\n ")
                    .append("============================\n");
        }
        sendMessages(chatId, sb.toString());
    }

    ///  traffic for bottom passenger
    private void showTrafficMenu(Long chatId) throws TelegramApiException {
        SendMessage sendMessage = new SendMessage();
        sendMessage.setChatId(chatId);
        sendMessage.setText("\uD83D\uDCB0 Select a fare:");

        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        List<InlineKeyboardButton> row1 = new ArrayList<>();
        InlineKeyboardButton economyButton = new InlineKeyboardButton();
        economyButton.setText("\uD83D\uDCB2 Economy");
        economyButton.setCallbackData("traffic_set_ECONOMY");
        InlineKeyboardButton comfortButton = new InlineKeyboardButton();
        comfortButton.setText("\uD83D\uDE98 Comfort");
        comfortButton.setCallbackData("traffic_set_COMFORT");
        row1.add(economyButton);
        row1.add(comfortButton);

        List<InlineKeyboardButton> row2 = getInlineKeyboardButtons();

        List<InlineKeyboardButton> row3 = new ArrayList<>();
        InlineKeyboardButton premierButton = new InlineKeyboardButton();
        premierButton.setText("\uD83C\uDF1F Premium");
        premierButton.setCallbackData("traffic_set_PREMIER");
        InlineKeyboardButton childButton = new InlineKeyboardButton();
        childButton.setText("\uD83E\uDDD2 Children");
        childButton.setCallbackData("traffic_set_CHILD");
        row3.add(premierButton);
        row3.add(childButton);

        List<InlineKeyboardButton> row4 = new ArrayList<>();
        InlineKeyboardButton expressButton = new InlineKeyboardButton();
        expressButton.setText("⚡ Express");
        expressButton.setCallbackData("traffic_set_EXPRESS");
        row4.add(expressButton);

        rows.add(row1);
        rows.add(row2);
        rows.add(row3);
        rows.add(row4);

        markup.setKeyboard(rows);
        sendMessage.setReplyMarkup(markup);

        execute(sendMessage);
    }

    /// bottom for click
    private static List<InlineKeyboardButton> getInlineKeyboardButtons() {
        List<InlineKeyboardButton> row2 = new ArrayList<>();
        InlineKeyboardButton comfortPlusButton = new InlineKeyboardButton();
        comfortPlusButton.setText("✨\uD83D\uDE96 Comfort Plus  ");
        comfortPlusButton.setCallbackData("traffic_set_COMFORT_PLUS");
        InlineKeyboardButton businessButton = new InlineKeyboardButton();
        businessButton.setText("\uD83D\uDCBC Business");
        businessButton.setCallbackData("traffic_set_BUSINESS");
        row2.add(comfortPlusButton);
        row2.add(businessButton);
        return row2;
    }

    /// get Address reader json major information get
    private String getAddress(double lat, double lng) {
        ///  coordinate ni   Stringda  address haqida ma`lumot beradi reverse uchun
        String url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=" + lat + "&lon=" + lng;
        RestTemplate restTemplate = new RestTemplate();
        /// restTemplate tashqi  api ishlatishga  yordam beradi o`zimni  loyhamda ishlatishim uchun
        Map<String, Object> response = restTemplate.getForObject(url, Map.class);
        if (response != null && response.containsKey("address")) {
            Map<String, Object> address = (Map<String, Object>) response.get("address");


            String house = (String) address.getOrDefault("house_number", "");
            String road = (String) address.getOrDefault("road", "");
            String residential = (String) address.getOrDefault("residential", "");
            String county = (String) address.getOrDefault("county", "");
            String city = (String) address.getOrDefault("city", "");

            return String.join(", ",
                    house, road, residential, county, city
            ).replaceAll("(^,\\s*|,\\s*$)", "");
        }
        return "❓ Unknown address ";
    }


    @SneakyThrows
    /// complete order for passenger
    private void completeOrder(Long chatId) {
        Optional<User> userOpt = userRepository.findByUserTelChatId(chatId);
        if (userOpt.isEmpty() || !userOpt.get().getRole().equals(Roles.PASSENGER)) {
            sendMessages(chatId, " The order is available for passengers only. \uD83D\uDEAB\uD83E\uDDF3\n");
            return;
        }

        Location first = firstLocationMap.get(chatId);
        Location second = secondLocationMap.get(chatId);
        String tariff = selectedTariffMap.get(chatId);
        Map<String, String> orderData = tempOrderData.get(chatId);
        String whoGoes = (orderData != null) ? orderData.get("whoGoes") : "";

        if (first == null || second == null || tariff == null) {
            sendMessages(chatId, " To create an order, all information (locations and fare) is required. \uD83D\uDCCC\n");
            if (tariff == null) {
                showTrafficMenu(chatId);
            } else {
                sendLocationRequest(chatId, "\uD83D\uDCCD Please send the starting or destination location:\n");
            }
            return;
        }

        Order order = new Order();
        order.setPassenger(userOpt.get());
        try {
            order.setTariff(Tariff.valueOf(tariff));
        } catch (IllegalArgumentException e) {
            sendMessages(chatId, "Invalid fare selected. Please choose again. \uD83D\uDD04 ");
            showTrafficMenu(chatId);
            return;
        }
        order.setStartLocation(first.getLatitude() + "," + first.getLongitude());
        order.setEndLocation(second.getLatitude() + "," + second.getLongitude());
        order.setPayment(Payments.PENDING);
        order.setCreatedAt(LocalDateTime.now());
        orderRepository.save(order);

        sendMessages(chatId, "🎉 Order successfully created! \uD83D\uDE96 Searching for a driver...\n");

        /// Send cancel button to passenger
        SendMessage cancelMessage = new SendMessage();
        cancelMessage.setChatId(chatId);
        cancelMessage.setText("\uD83D\uDEAB To cancel the order, press the button below:");

        InlineKeyboardMarkup cancelMarkup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> cancelRows = new ArrayList<>();
        List<InlineKeyboardButton> cancelRow = new ArrayList<>();

        InlineKeyboardButton cancelButton = new InlineKeyboardButton();
        cancelButton.setText("\uD83D\uDEAB Cancel ");
        cancelButton.setCallbackData("cancel_order_" + order.getId());
        cancelRow.add(cancelButton);

        cancelRows.add(cancelRow);
        cancelMarkup.setKeyboard(cancelRows);
        cancelMessage.setReplyMarkup(cancelMarkup);

        execute(cancelMessage);

        notifyDriversAboutOrder(order, whoGoes);

        firstLocationMap.remove(chatId);
        secondLocationMap.remove(chatId);
        selectedTariffMap.remove(chatId);
        tempOrderData.remove(chatId);
        userState.put(chatId, TelegramStatus.STARTED);
        showMenu(chatId);
    }

    /// notify  driver dor book
    private void notifyDriversAboutOrder(Order order, String whoGoes) throws TelegramApiException {
        String startAddress = getAddressFromString(order.getStartLocation());
        String endAddress = getAddressFromString(order.getEndLocation());

        List<Driver> drivers = driverRepository.findAll();
        for (Driver driver : drivers) {
            SendMessage message = new SendMessage();
            message.setChatId(driver.getDriverTelChatId());
            message.setText("\uD83C\uDD95 New order:" + order.getId() + "\n" +
                    "\uD83D\uDCB0 Fare:  " + order.getTariff() + "\n" +
                    "\uD83D\uDC65 Who will go: " + whoGoes + "\n" +
                    "\uD83D\uDCCD Starting location: " + startAddress + "\n" +
                    "\uD83D\uDCCD Destination: " + endAddress + "\n" +
                    "✅ To accept, press the button below:");

            InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
            List<List<InlineKeyboardButton>> rows = new ArrayList<>();
            List<InlineKeyboardButton> row = new ArrayList<>();

            InlineKeyboardButton acceptButton = new InlineKeyboardButton();
            acceptButton.setText("✅  Accept");
            acceptButton.setCallbackData("accept_order_" + order.getId());
            row.add(acceptButton);

            rows.add(row);
            markup.setKeyboard(rows);
            message.setReplyMarkup(markup);

            execute(message);
        }
    }

    ///  split  verilgulgacha bo`lgan  soni oladi va masivga  saqlaydi
    /// bu yerda birinchi kenglikni va keyin uzunlikni  double ga  pasrse qilib  saqlaydi
    private String getAddressFromString(String latLng) {
        String[] parts = latLng.split(",");
        double lat = Double.parseDouble(parts[0]);
        double lng = Double.parseDouble(parts[1]);
        return getAddress(lat, lng);
    }


    ///  accept order for diver
    private void acceptOrder(Long chatId, Long orderId) throws TelegramApiException {
        Optional<Order> orderOpt = orderRepository.findById(orderId);
        if (orderOpt.isEmpty() || !orderOpt.get().getPayment().equals(Payments.PENDING)) {
            sendMessages(chatId, "\uD83D\uDEAB Order not found or already accepted. ");
            return;
        }
        Driver driver = getDriverByChatId(chatId);
        if (driver == null) {
            sendMessages(chatId, "\uD83D\uDE96  You are not registered as a driver.");
            return;
        }
        Order order = orderOpt.get();
        order.setDriver(driver);
        order.setPayment(Payments.SUCCESS);
        orderRepository.save(order);

        sendMessages(chatId, "\uD83D\uDED2  Order #" + orderId + " ✅ Accepted! \uD83D\uDEE3️ Press the complete button when you arrive at the destination.\n");
        sendFinishButton(chatId, orderId);

        sendMessages(order.getPassenger().getUserTelChatId(), "\uD83C\uDF89 Your order has been accepted! \uD83D\uDE96 Driver: " + driver.getFirstName());
    }

    /// driver  edi  book
    private void sendFinishButton(Long chatId, Long orderId) throws TelegramApiException {
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText(" \uD83D\uDFE2 To complete the order, press the button below:");
        ///  bottom for click
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        List<InlineKeyboardButton> row = new ArrayList<>();

        InlineKeyboardButton finishButton = new InlineKeyboardButton();
        finishButton.setText("\uD83D\uDFE2 Complete order ");
        /// response send call back
        finishButton.setCallbackData("finish_order_" + orderId);
        row.add(finishButton);

        rows.add(row);
        markup.setKeyboard(rows);
        message.setReplyMarkup(markup);

        execute(message);
    }

    ///  order  finished
    private void finishOrder(Long chatId, Long orderId) {
        Optional<Order> orderOpt = orderRepository.findById(orderId);
        if (orderOpt.isEmpty() || !orderOpt.get().getPayment().equals(Payments.SUCCESS)) {
            sendMessages(chatId, "\uD83D\uDD75️\u200D♂️ Order not found or not completed. ");
            return;
        }
        Order order = orderOpt.get();
        if (!order.getDriver().getDriverTelChatId().equals(chatId)) {
            sendMessages(chatId, "\uD83D\uDEAB You cannot complete this order. ");
            return;
        }

        order.setPayment(Payments.COMPLETED);
        orderRepository.save(order);

        sendMessages(chatId, "\uD83D\uDCDD Orders  " + orderId + " Completed! \uD83C\uDF89");
        requestReview(order.getPassenger().getUserTelChatId(), order.getDriver().getId());
    }

    ///   Orders Cancel
    private void cancelOrder(Long chatId, Long orderId) {
        Optional<Order> orderOpt = orderRepository.findById(orderId);
        if (orderOpt.isEmpty() || !orderOpt.get().getPayment().equals(Payments.PENDING)) {
            sendMessages(chatId, " \uD83D\uDEAB  The order was not canceled because it has already been accepted or was not found. ");
            return;
        }
        Order order = orderOpt.get();
        if (!order.getPassenger().getUserTelChatId().equals(chatId)) {
            sendMessages(chatId, "\uD83D\uDEAB You cannot cancel this order. ");
            return;
        }
        order.setPayment(Payments.CANCELLED);
        orderRepository.save(order);

        sendMessages(chatId, "\uD83D\uDED2 Order completed! " + orderId + "\uD83D\uDEAB  Order canceled! ");
    }

    /// show orders for  driver
    private void showNewOrders(Long chatId) {
        Driver driver = getDriverByChatId(chatId);
        if (driver == null) {
            sendMessages(chatId, "\uD83D\uDEAB  You are not registered as a driver.");
            return;
        }
        List<Order> pendingOrders = orderRepository.findByPayment(Payments.PENDING);
        if (pendingOrders.isEmpty()) {
            sendMessages(chatId, "\uD83D\uDD52 There are no new orders yet. ");
            return;
        }
        StringBuilder sb = new StringBuilder("\uD83D\uDCCB New orders:\n\n");
        for (Order order : pendingOrders) {
            String startAddress = getAddressFromString(order.getStartLocation());
            String endAddress = getAddressFromString(order.getEndLocation());
            sb.append("\uD83D\uDCDD Order ").append(order.getId()).append("\n")
                    .append("\uD83D\uDCB0 Fare: ").append(order.getTariff()).append("\n")
                    .append("\uD83D\uDCCD Starting location: ").append(startAddress).append("\n")
                    .append("\uD83D\uDCCD Destination: ").append(endAddress).append("\n\n")
                    .append("=======   =======  ======\n");
        }
        sendMessages(chatId, sb.toString());
    }

    /// send location  letter users
    private void sendLocationRequest(Long chatId, String messageText) throws TelegramApiException {
        SendMessage sendMessage = new SendMessage();
        sendMessage.setChatId(chatId);
        sendMessage.setText(messageText);
        execute(sendMessage);
    }

    ///  get chatId database
    private Driver getDriverByChatId(Long chatId) {
        return driverRepository.findByDriverTelChatId(chatId).orElse(null);
    }

    ///  check  user and driver for database [true or false]
    private boolean isRegistered(Long chatId) {
        return userRepository.findByUserTelChatId(chatId).isPresent() || driverRepository.findByDriverTelChatId(chatId).isPresent();
    }

    @SneakyThrows
    /// send letter for user and driver
    private void sendMessages(Long chatId, String message) {
        SendMessage sendMessage = new SendMessage();
        sendMessage.setChatId(chatId);
        sendMessage.setText(message);
        execute(sendMessage);
    }

    @SneakyThrows
    /// show menu  user and driver
    private void showMenu(Long chatId) {
        Optional<User> userOpt = userRepository.findByUserTelChatId(chatId);
        if (userOpt.isPresent()) {
            if (userOpt.get().getRole().equals(Roles.PASSENGER)) {
                ///  choose  menu
                passengerMenu(chatId);
            } else if (userOpt.get().getRole().equals(Roles.DRIVER)) {
                ///  this chooses menu
                driverMenu(chatId);
            }
            return;
        }
        /// add check  driver for true or false
        Optional<Driver> driverOpt = driverRepository.findByDriverTelChatId(chatId);
        if (driverOpt.isPresent()) {
            driverMenu(chatId);
            return;
        }
        sendMessages(chatId, "📌 Please register first: /registration ");
    }

    @SneakyThrows
    /// passenger show menu  display
    private void passengerMenu(Long chatId) {
        SendMessage sendMessage = new SendMessage();

        sendMessage.setChatId(chatId);
        sendMessage.setText("\uD83D\uDCCB Select a menu:\n ");

        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        List<InlineKeyboardButton> row1 = new ArrayList<>();
        InlineKeyboardButton changeRoleButton = new InlineKeyboardButton();
        changeRoleButton.setText("\uD83D\uDD04 Change Role: ");
        changeRoleButton.setCallbackData("change_role");
        InlineKeyboardButton profileButton = new InlineKeyboardButton();
        profileButton.setText("\uD83D\uDC64 My Profile ");
        profileButton.setCallbackData("my_profile");
        row1.add(changeRoleButton);
        row1.add(profileButton);

        List<InlineKeyboardButton> row2 = new ArrayList<>();
        InlineKeyboardButton ordersButton = new InlineKeyboardButton();
        ordersButton.setText("\uD83D\uDED2 My Orders ");
        ordersButton.setCallbackData("my_orders");
        InlineKeyboardButton bookButton = new InlineKeyboardButton();
        bookButton.setText("\uD83D\uDCDD Place an order ");
        bookButton.setCallbackData("book_set");
        row2.add(ordersButton);
        row2.add(bookButton);

        rows.add(row1);
        rows.add(row2);

        markup.setKeyboard(rows);
        sendMessage.setReplyMarkup(markup);

        execute(sendMessage);
    }

    @SneakyThrows
    ///  driver menu  display
    private void driverMenu(Long chatId) {
        SendMessage sendMessage = new SendMessage();
        sendMessage.setChatId(chatId);
        sendMessage.setText("\uD83D\uDCCB Select a menu:");

        ///  class create  inline bottom
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        ///  set list memory
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        ///  string  example [change_role] and callBack  request
        List<InlineKeyboardButton> row1 = new ArrayList<>();
        InlineKeyboardButton changeRoleButton = new InlineKeyboardButton();
        changeRoleButton.setText("\uD83D\uDD04 Change role: ");
        changeRoleButton.setCallbackData("change_role");
        InlineKeyboardButton profileButton = new InlineKeyboardButton();
        profileButton.setText("\uD83D\uDC64 My profile: ");
        profileButton.setCallbackData("my_profile");
        row1.add(changeRoleButton);
        row1.add(profileButton);

        List<InlineKeyboardButton> row2 = new ArrayList<>();
        InlineKeyboardButton ordersButton = new InlineKeyboardButton();
        ordersButton.setText("\uD83D\uDED2 My orders: ");
        ordersButton.setCallbackData("my_orders");
        InlineKeyboardButton reviewButton = new InlineKeyboardButton();
        reviewButton.setText("\uD83D\uDDC2️ My reviews: ");
        reviewButton.setCallbackData("my_review");
        row2.add(ordersButton);
        row2.add(reviewButton);

        List<InlineKeyboardButton> row3 = new ArrayList<>();
        InlineKeyboardButton newOrdersButton = new InlineKeyboardButton();
        newOrdersButton.setText("\uD83C\uDD95 New orders: ");
        newOrdersButton.setCallbackData("new_orders");
        row3.add(newOrdersButton);

        /// add list row
        rows.add(row1);
        rows.add(row2);
        rows.add(row3);

        ///  set bottom
        markup.setKeyboard(rows);
        sendMessage.setReplyMarkup(markup);
        ///  send telegram api result for user
        execute(sendMessage);
    }

    @SneakyThrows
    ///  display orders
    private void displayOrders(Long chatId) {
        Optional<User> userOpt = userRepository.findByUserTelChatId(chatId);
        Optional<Driver> driverOpt = driverRepository.findByDriverTelChatId(chatId);
        List<Order> orders = new ArrayList<>();
        if (userOpt.isPresent() && userOpt.get().getRole().equals(Roles.PASSENGER)) {
            orders = orderRepository.findByPassengerId(userOpt.get().getId());
        } else if (driverOpt.isPresent()) {
            orders = orderRepository.findByDriverId(driverOpt.get().getId());
        } else {
            sendMessages(chatId, " \uD83D\uDCDD  Please register first. ");
            return;
        }
        if (orders.isEmpty()) {
            sendMessages(chatId, "You have no orders.\n");
            return;
        }
        StringBuilder sb = new StringBuilder(" 📋 Orders :\n\n");
        for (Order order : orders) {
            String startAddress = getAddressFromString(order.getStartLocation());
            String endAddress = getAddressFromString(order.getEndLocation());
            sb.append("=======   =========  ======= \n\n")
                    .append("Order #").append(order.getId()).append("\n")
                    .append("\uD83D\uDCB0 Fare : ").append(order.getTariff()).append("\n")
                    .append("\uD83D\uDCCD Starting point:  ").append(startAddress).append("\n")
                    .append("\uD83D\uDCCD  Destination:  ").append(endAddress).append("\n")
                    .append("\uD83D\uDCCA Status : ").append(order.getPayment()).append("\n\n")
                    .append("=======   =========  =======");
        }
        sendMessages(chatId, sb.toString());
    }

    @SneakyThrows

    ///  show User and driver  Profile
    private void showUserProfile(Long chatId) {
        Optional<User> userOpt = userRepository.findByUserTelChatId(chatId);
        if (userOpt.isPresent()) {
            User user = userOpt.get();
            StringBuilder sb = new StringBuilder("👤 Profile\n\n");
            sb.append("======================== \n\n")
                    .append("First Name : ").append(user.getFirstName()).append("\n")
                    .append("Last Name : ").append(user.getLastName()).append("\n")
                    .append("Phone Number : ").append(user.getPhoneNumber()).append("\n")
                    .append("Rol: ").append(user.getRole()).append("\n\n")
                    .append("========================");
            sendMessages(chatId, sb.toString());
            return;
        }
        Optional<Driver> driverOpt = driverRepository.findByDriverTelChatId(chatId);
        if (driverOpt.isPresent()) {
            Driver driver = driverOpt.get();
            StringBuilder sb = new StringBuilder("👤 Profile:\n");
            sb.append("======================== \n\n")
                    .append("First Name : ").append(driver.getFirstName()).append("\n")
                    .append("Last Name : ").append(driver.getLastName()).append("\n")
                    .append("Phone Number : ").append(driver.getPhoneNumber()).append("\n")
                    .append("Rol: ").append(Roles.DRIVER).append("\n")
                    .append("Driver’s license : ").append(driver.getLicense()).append("\n")
                    .append("Car : ").append(driver.getBrand()).append(" \n")
                    .append("Car`s Model : ").append(driver.getModel()).append("\n ")
                    .append("Car`s Color : ").append(driver.getColor()).append("\n")
                    .append("Car`s Number : ").append(driver.getCarNumber()).append("\n\n")
                    .append("=========================\n");
            sendMessages(chatId, sb.toString());
            return;
        }
        sendMessages(chatId, "Please register first.\n");
    }

    @Override
    public String getBotToken() {
        return "7566831789:AAFXYheyZxiRiWirS9UmhZQrcdo2sw6ssds";
    }

    @Override
    public String getBotUsername() {
        return "yandex_cap_bot";
    }


}