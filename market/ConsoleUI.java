package shop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.Map;
import java.util.NavigableSet;
import java.util.List;
import java.util.Optional;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;

public class ConsoleUI {

    private final Scanner scanner;
    private ShopData data;
    private final ActionLogger actions;
    private final AdminAccess admin;
    private final Cart cart = new Cart();
    private final RecentlyViewed recent = new RecentlyViewed(ShopConfig.getInstance().getRecentCapacity());
    private final PriceHistoryObserver priceHistory = new PriceHistoryObserver();
    private final CommandHistory history;
    private final DefaultShopMediator mediator;

    @FunctionalInterface
    private interface DemoAction {
        void run() throws Exception;
    }

    public ConsoleUI(Scanner scanner, ShopData data, ActionLogger actions) {
        this.scanner = scanner;
        this.data = data;
        this.actions = actions;
        this.admin = new AdminAccess(scanner);
        this.history = new CommandHistory(50, this::save);
        this.mediator = new DefaultShopMediator(() -> this.data, cart, recent, actions, this::save,
                this::writeInvoiceFile, message -> System.out.println(message));
        wireObservers();
    }

    private void wireObservers() {
        Catalog catalog = data.getCatalog();
        catalog.addObserver(new LowStockAlertObserver(message -> System.out.println(message)));
        catalog.addObserver(priceHistory);
        catalog.addObserver(new AuditLogObserver(actions));
    }

    public void run() {
        try {
            boolean running = true;
            while (running) {
                printMainMenu();
                int choice = readInt("Ваш вибір: ");
                actions.log("Пункт меню " + choice + ": " + menuTitle(choice));
                try {
                    switch (choice) {
                        case 1 -> browse(() -> data.getCatalog().getAll());
                        case 2 -> searchProducts();
                        case 3 -> addProduct();
                        case 4 -> editProduct();
                        case 5 -> deleteProduct();
                        case 6 -> cartMenu();
                        case 7 -> showInvoices();
                        case 8 -> reportsMenu();
                        case 9 -> demonstrateCopying();
                        case 10 -> demonstrateExceptions();
                        case 11 -> demonstrateGenerics();
                        case 12 -> importProducts();
                        case 13 -> findBySku();
                        case 14 -> exportReport();
                        case 15 -> demonstrateValidation();
                        case 16 -> runBenchmark();
                        case 17 -> filesMenu();
                        case 18 -> demonstratePersistence();
                        case 19 -> demonstrateLogRotation();
                        case 20 -> collectionsMenu();
                        case 21 -> patternsMenu();
                        case 22 -> behaviorMenu();
                        case 0 -> running = false;
                        default -> System.out.println("Невірний пункт меню");
                    }
                } catch (RuntimeException e) {
                    System.out.println("Непередбачена помилка: " + e);
                    AppLogger.error("Непередбачена помилка в меню", e);
                }
            }
        } finally {
            save();
            actions.log("Завершення роботи, дані збережено");
            System.out.println("Дані збережено. До побачення!");
        }
    }

    private void printMainMenu() {
        System.out.println();
        System.out.println("===== ІНТЕРНЕТ-МАГАЗИН =====");
        System.out.println("1. Каталог товарів");
        System.out.println("2. Пошук і фільтр за ціною");
        System.out.println("3. Додати товар");
        System.out.println("4. Змінити товар");
        System.out.println("5. Видалити товар");
        System.out.println("6. Кошик");
        System.out.println("7. Історія рахунків і статуси");
        System.out.println("8. Звіти");
        System.out.println("9. Демонстрація поверхневого та глибокого копіювання");
        System.out.println("10. Демонстрація власних винятків");
        System.out.println("11. Демонстрація узагальнень, Optional і wildcard");
        System.out.println("12. Імпорт товарів із CSV");
        System.out.println("13. Пошук за артикулом");
        System.out.println("14. Експорт звіту (консоль і файл)");
        System.out.println("15. Демонстрація регулярних виразів");
        System.out.println("16. Бенчмарк конкатенації рядків");
        System.out.println("17. Файли, формати та резервні копії");
        System.out.println("18. Демонстрація: збереження, перезапуск, завантаження");
        System.out.println("19. Демонстрація ротації журналу дій");
        System.out.println("20. Колекції, сортування, дерево та бенчмарк (ЛР8)");
        System.out.println("21. Породжувальні шаблони (ЛР9)");
        System.out.println("22. Поведінкові шаблони (ЛР10)");
        System.out.println("0. Вихід");
    }

    private int pageSize() {
        return ShopConfig.getInstance().getPageSize();
    }

    private String menuTitle(int choice) {
        return switch (choice) {
            case 1 -> "каталог";
            case 2 -> "пошук";
            case 3 -> "додати товар";
            case 4 -> "змінити товар";
            case 5 -> "видалити товар";
            case 6 -> "кошик";
            case 7 -> "рахунки";
            case 8 -> "звіти";
            case 9 -> "копіювання";
            case 10 -> "винятки";
            case 11 -> "узагальнення";
            case 12 -> "імпорт CSV";
            case 13 -> "пошук за артикулом";
            case 14 -> "експорт звіту";
            case 15 -> "регулярні вирази";
            case 16 -> "бенчмарк";
            case 17 -> "файли та резервні копії";
            case 18 -> "демонстрація збереження";
            case 19 -> "демонстрація ротації журналу";
            case 20 -> "колекції та алгоритми";
            case 21 -> "породжувальні шаблони";
            case 22 -> "поведінкові шаблони";
            case 0 -> "вихід";
            default -> "невідомий пункт";
        };
    }

    private void printHeader() {
        System.out.println(String.format("%-4s %-8s %-12s %-24s %10s %6s %-12s %s",
                "ID", "Артикул", "Категорія", "Назва", "Ціна", "К-сть", "Статус", "Деталі"));
        System.out.println("-".repeat(114));
    }

    private void reportError(Exception e) {
        System.out.println("Помилка: " + e.getMessage());
        AppLogger.error(e.getClass().getSimpleName(), e);
    }

    private void browse(Supplier<List<Product>> source) {
        int page = 1;
        while (true) {
            List<Product> items = source.get();
            if (items.isEmpty()) {
                System.out.println("Товарів не знайдено");
                return;
            }
            int total = Catalog.pageCount(items.size(), pageSize());
            if (page > total) {
                page = total;
            }
            System.out.println();
            System.out.println("Сторінка " + page + " з " + total + " (товарів: " + items.size() + ")");
            printHeader();
            for (Product p : Catalog.page(items, page, pageSize())) {
                System.out.println(p);
            }
            System.out.print("[n] наступна, [p] попередня, [число] перейти на сторінку, [a] додати в кошик, [q] назад: ");
            String cmd = scanner.hasNextLine() ? scanner.nextLine().trim().toLowerCase() : "q";
            if (cmd.equals("n")) {
                if (page < total) {
                    page++;
                } else {
                    System.out.println("Це остання сторінка");
                }
            } else if (cmd.equals("p")) {
                if (page > 1) {
                    page--;
                } else {
                    System.out.println("Це перша сторінка");
                }
            } else if (cmd.equals("a")) {
                addToCart();
            } else if (cmd.equals("q")) {
                return;
            } else {
                try {
                    int target = Parsers.parseInt("сторінка", cmd);
                    if (target >= 1 && target <= total) {
                        page = target;
                    } else {
                        System.out.println("Такої сторінки немає");
                    }
                } catch (InvalidInputException e) {
                    System.out.println("Невідома команда: " + cmd);
                }
            }
        }
    }

    private void searchProducts() {
        String text = readLine("Текст для пошуку (назва, категорія, автор; порожньо - без фільтра): ");
        String min = readLine("Мінімальна ціна (порожньо - без обмеження): ");
        String max = readLine("Максимальна ціна (порожньо - без обмеження): ");
        try {
            double minPrice = min.isBlank() ? 0 : Parsers.parseDouble("мінімальна ціна", min);
            double maxPrice = max.isBlank() ? Double.MAX_VALUE : Parsers.parseDouble("максимальна ціна", max);
            SearchCriteria criteria = new SearchCriteria(text, minPrice, maxPrice);
            browse(() -> data.getCatalog().search(criteria));
        } catch (InvalidInputException e) {
            reportError(e);
        }
    }

    private void addProduct() {
        StringBuilder categories = new StringBuilder("Категорії:");
        List<ProductCreator> creators = ProductCreators.all();
        for (int i = 0; i < creators.size(); i++) {
            categories.append(i == 0 ? " " : ", ").append(i + 1).append(" - ").append(creators.get(i).getCategoryName());
        }
        System.out.println(categories);
        int type = readInt("Оберіть категорію: ");
        try {
            ProductCreator creator = ProductCreators.byMenuNumber(type);
            String name = readLine("Назва: ");
            double price = readDouble("Ціна: ");
            int stock = readInt("Кількість на складі: ");
            String specific = readLine(creator.getSpecificLabel() + ": ");
            Product product = creator.createProduct(data.getCatalog().peekNextId(), name, price, stock, specific);
            history.execute(new AddProductCommand(data.getCatalog(), product));
            mediator.notifyEvent(this, new ShopEvent(ShopEventType.PRODUCT_ADDED, product,
                    "Додано товар " + product.getSku() + " " + product.getName()));
            System.out.println("Товар додано з ID " + product.getId() + ", артикул " + product.getSku()
                    + " (створив " + creator.getClass().getSimpleName() + ", дію можна скасувати)");
        } catch (InvalidInputException e) {
            reportError(e);
        }
    }

    private void editProduct() {
        int id = readInt("ID товару для зміни: ");
        try {
            Product product = data.getCatalog().get(id);
            recent.view(product);
            System.out.println("Поточні дані:");
            printHeader();
            System.out.println(product);
            System.out.println("Залиште поле порожнім, щоб не змінювати його");
            List<Command> changes = new ArrayList<>();
            String name = readLine("Нова назва: ");
            if (!name.isBlank()) {
                changes.add(new RenameProductCommand(product, name));
            }
            String price = readLine("Нова ціна: ");
            if (!price.isBlank()) {
                changes.add(new ChangePriceCommand(product, Parsers.parseDouble("ціна", price)));
            }
            String stock = readLine("Нова кількість: ");
            if (!stock.isBlank()) {
                changes.add(new ChangeStockCommand(product, Parsers.parseInt("кількість", stock)));
            }
            String specific = readLine("Нове значення (" + product.getSpecificLabel() + "): ");
            if (!specific.isBlank()) {
                changes.add(new ChangeSpecificCommand(product, specific));
            }
            if (changes.isEmpty()) {
                System.out.println("Змін немає");
                return;
            }
            history.execute(new MacroCommand("Редагування " + product.getSku(), changes));
            System.out.println("Товар оновлено (дію можна скасувати)");
        } catch (EntityNotFoundException | InvalidInputException e) {
            reportError(e);
        }
    }

    private void deleteProduct() {
        int id = readInt("ID товару для видалення: ");
        data.getCatalog().find(id).ifPresentOrElse(
                product -> {
                    history.execute(new RemoveProductCommand(data.getCatalog(), product));
                    mediator.notifyEvent(this, new ShopEvent(ShopEventType.PRODUCT_REMOVED, product,
                            "Видалено товар " + product.getSku() + " " + product.getName()));
                    System.out.println("Товар видалено: " + product.getName() + " (дію можна скасувати)");
                },
                () -> System.out.println("Товар з ID " + id + " не знайдено"));
    }

    private void addToCart() {
        int id = readInt("ID товару: ");
        int qty = readInt("Кількість: ");
        try {
            Product product = data.getCatalog().get(id);
            cart.add(product, qty);
            recent.view(product);
            System.out.println("Додано в кошик: " + product.getName());
        } catch (EntityNotFoundException | InsufficientStockException | InvalidInputException e) {
            reportError(e);
        }
    }

    private void cartMenu() {
        boolean back = false;
        while (!back) {
            showCart();
            System.out.println("1. Додати товар у кошик");
            System.out.println("2. Видалити товар з кошика");
            System.out.println("3. Очистити кошик");
            System.out.println("4. Оформити замовлення");
            System.out.println("5. Обрати тип покупця (абстрактна фабрика)");
            System.out.println("0. Назад");
            int choice = readInt("Ваш вибір: ");
            switch (choice) {
                case 1 -> addToCart();
                case 2 -> {
                    int id = readInt("ID товару: ");
                    System.out.println(cart.remove(id) ? "Видалено з кошика" : "Товару немає в кошику");
                }
                case 3 -> {
                    cart.clear();
                    System.out.println("Кошик очищено");
                }
                case 4 -> checkout();
                case 5 -> chooseCustomerType();
                case 0 -> back = true;
                default -> System.out.println("Невірний пункт меню");
            }
        }
    }

    private void showCart() {
        System.out.println();
        System.out.println("----- КОШИК -----");
        System.out.println("Тип покупця: " + cart.getCustomerType().getLabel());
        if (cart.isEmpty()) {
            System.out.println("Кошик порожній");
            return;
        }
        System.out.println(String.format("%-4s %-24s %5s %11s %10s %12s", "ID", "Назва", "К-сть", "Ціна", "Доставка", "Сума"));
        for (CartItem item : cart.getItems()) {
            Product p = item.getProduct();
            System.out.println(String.format("%-4d %-24s %5d %11.2f %10.2f %12.2f",
                    p.getId(), p.getName(), item.getQuantity(), item.getUnitPrice(), item.getShipping(), item.getSubtotal()));
        }
        System.out.println(String.format("Разом без ПДВ (зі знижками та доставкою): %.2f", cart.getTotal()));
    }

    private void chooseCustomerType() {
        CustomerType[] types = CustomerType.values();
        for (int i = 0; i < types.length; i++) {
            System.out.println((i + 1) + ". " + types[i].getLabel() + " (" + types[i].createFactory().name() + ")");
        }
        int choice = readInt("Тип покупця (0 - без змін): ");
        if (choice >= 1 && choice <= types.length) {
            cart.setCustomerType(types[choice - 1]);
            actions.log("Тип покупця в кошику: " + types[choice - 1].getLabel());
            System.out.println("Обрано тип покупця: " + types[choice - 1].getLabel() + ", ціни в кошику перераховано");
        }
    }

    private void checkout() {
        if (cart.isEmpty()) {
            System.out.println("Кошик порожній");
            return;
        }
        String name = readLine("Ім'я та прізвище покупця: ");
        String email = readLine("Email: ");
        String phone = readLine("Телефон: ");
        CheckoutContext context = new CheckoutContext(cart, data, name, email, phone, false);
        try {
            CheckoutChain.standard().handle(context);
            Invoice invoice = context.getInvoice();
            cart.clear();
            mediator.notifyEvent(this, new ShopEvent(ShopEventType.INVOICE_CREATED, invoice,
                    "Оформлено рахунок №" + invoice.getNumber() + " для " + invoice.getCustomerName()
                            + " (" + invoice.getCustomerType().getLabel() + ")"));
            System.out.println();
            System.out.println(invoice.format());
        } catch (ShopException | InvalidInputException e) {
            System.out.println("Замовлення не оформлено, зупинено на ланці \"" + context.getCurrentHandler() + "\"");
            reportError(e);
        }
    }

    private void showInvoices() {
        Repository<Invoice, Integer> invoices = data.getInvoices();
        if (invoices.isEmpty()) {
            System.out.println("Рахунків ще немає");
            return;
        }
        invoices.findAll().forEach(System.out::println);
        int number = readInt("Номер рахунку для перегляду (0 - назад): ");
        invoices.findById(number).ifPresentOrElse(
                invoice -> {
                    System.out.println(invoice.format());
                    changeInvoiceStatus(invoice);
                },
                () -> {
                    if (number != 0) {
                        System.out.println("Рахунок №" + number + " не знайдено");
                    }
                });
    }

    private void changeInvoiceStatus(Invoice invoice) {
        System.out.println("Стан: " + invoice.getStatus().getLabel() + " (" + invoice.getStatus().state().description() + ")");
        List<OrderStatus> next = invoice.getStatus().nextStatuses();
        if (next.isEmpty()) {
            System.out.println("Статус \"" + invoice.getStatus().getLabel() + "\" є кінцевим");
            return;
        }
        System.out.println("Можна змінити статус на:");
        for (int i = 0; i < next.size(); i++) {
            System.out.println((i + 1) + ". " + next.get(i).getLabel());
        }
        int choice = readInt("Новий статус (0 - без змін): ");
        if (choice < 1 || choice > next.size()) {
            return;
        }
        OrderStatus target = next.get(choice - 1);
        PaymentStrategy payment = null;
        if (target == OrderStatus.PAID) {
            Optional<PaymentStrategy> chosen = choosePayment();
            if (chosen.isEmpty()) {
                return;
            }
            payment = chosen.get();
        }
        try {
            StatusChanges.forTarget(target, payment).execute(invoice, mediator);
            System.out.println("Статус змінено: " + invoice);
        } catch (InvalidStatusTransitionException e) {
            reportError(e);
        }
    }

    private Optional<PaymentStrategy> choosePayment() {
        List<PaymentStrategy> all = PaymentStrategies.all();
        System.out.println("Спосіб оплати:");
        for (int i = 0; i < all.size(); i++) {
            System.out.println((i + 1) + ". " + all.get(i).name() + " (" + all.get(i).instructions() + ")");
        }
        int choice = readInt("Оберіть спосіб (0 - скасувати): ");
        return choice >= 1 && choice <= all.size() ? Optional.of(all.get(choice - 1)) : Optional.empty();
    }

    private void reportsMenu() {
        boolean back = false;
        while (!back) {
            System.out.println();
            System.out.println("----- ЗВІТИ -----");
            System.out.println("1. Інвентаризація (по типах товарів)");
            System.out.println("2. Звіт про продажі");
            System.out.println("3. Табличний звіт по складу");
            System.out.println("4. Звіт по покупцях (шаблонний метод)");
            System.out.println("0. Назад");
            int choice = readInt("Ваш вибір: ");
            switch (choice) {
                case 1 -> inventoryReport();
                case 2 -> salesReport();
                case 3 -> System.out.println(TextReports.inventoryTable(data.getCatalog().getAll()));
                case 4 -> System.out.println(new CustomerReportTemplate().generate(data));
                case 0 -> back = true;
                default -> System.out.println("Невірний пункт меню");
            }
        }
    }

    private void inventoryReport() {
        if (data.getCatalog().size() == 0) {
            System.out.println("Каталог порожній");
            return;
        }
        System.out.println();
        System.out.println(new InventoryReportTemplate().generate(data));
    }

    private void salesReport() {
        System.out.println();
        System.out.println(new SalesReportTemplate().generate(data));
    }

    private void demonstrateCopying() {
        Optional<Product> found = data.getCatalog().findFirst(p -> p.getStock() >= 3);
        if (found.isEmpty()) {
            System.out.println("Для демонстрації потрібен товар із залишком щонайменше 3 шт.");
            return;
        }
        Product product = found.get();
        try {
            Cart original = new Cart();
            original.add(product, 1);
            Cart shallow = original.shallowCopy();
            Cart deep = original.deepCopy();
            System.out.println();
            System.out.println("Створено кошик із товаром \"" + product.getName() + "\" (1 шт.) та дві копії.");
            printCartState("Початковий стан", original, shallow, deep);
            original.add(product, 1);
            System.out.println();
            System.out.println("Зміна оригіналу: кількість товару збільшено на 1");
            printCartState("Після зміни кількості", original, shallow, deep);
            CartItem o = original.getItems().get(0);
            CartItem s = shallow.getItems().get(0);
            CartItem d = deep.getItems().get(0);
            System.out.println("Той самий об'єкт CartItem в оригіналі й поверхневій копії: " + (o == s));
            System.out.println("Той самий об'єкт CartItem в оригіналі й глибокій копії:    " + (o == d));
            original.clear();
            System.out.println();
            System.out.println("Очищення оригіналу: позицій в оригіналі " + original.getItems().size()
                    + ", у поверхневій копії " + shallow.getItems().size()
                    + ", у глибокій копії " + deep.getItems().size());
            System.out.println("Контейнер (Map) копіюється в обох випадках, різниця лише в позиціях CartItem.");
        } catch (InsufficientStockException e) {
            reportError(e);
        }
    }

    private void printCartState(String title, Cart original, Cart shallow, Cart deep) {
        System.out.println(title + ":");
        System.out.println("  оригінал:           " + original.getItems());
        System.out.println("  поверхнева копія:   " + shallow.getItems());
        System.out.println("  глибока копія:      " + deep.getItems());
    }

    private void demonstrateExceptions() {
        System.out.println();
        System.out.println("===== ДЕМОНСТРАЦІЯ ВЛАСНИХ ВИНЯТКІВ =====");
        demo("1. EntityNotFoundException: товар з неіснуючим ID", () -> data.getCatalog().get(9999));
        demo("2. EntityNotFoundException: рахунок з неіснуючим номером", () -> data.getInvoices().getById(777));
        demo("3. InsufficientStockException: замовлення 100000 шт. товару", () -> {
            Product first = data.getCatalog().getAll().stream().findFirst()
                    .orElseThrow(() -> new EntityNotFoundException("Товар", "перший"));
            new Cart().add(first, 100000);
        });
        demo("4. InvalidInputException: від'ємна ціна", () -> ProductCreators.byMenuNumber(2).createProduct(1, "Шапка", -10, 1, "M"));
        demo("5. InvalidInputException: текст замість числа", () -> Parsers.parseInt("кількість", "abc"));
        demo("6. InvalidStatusTransitionException: зі статусу \"Новий\" одразу в \"Доставлено\"", () ->
                Invoice.builder().number(999999).customerName("Демо Користувач").email("demo@example.com")
                        .phone("+380000000000").addLine(1, "Демо", 1, 100.0, 0.0, 0.0).build()
                        .changeStatus(OrderStatus.DELIVERED));
        demo("7. StorageException: запис у неіснуючий каталог", () ->
                DataStorage.save(data, Path.of("catalog-that-does-not-exist", "data.ser")));
        demoCorruptedFile();
    }

    private void demo(String title, DemoAction action) {
        System.out.println();
        System.out.println(">>> " + title);
        try {
            action.run();
            System.out.println("Виняток не виник");
        } catch (Exception e) {
            System.out.println("Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
            printDetails(e);
            AppLogger.error(title, e);
        } finally {
            System.out.println("(finally) сценарій завершено");
        }
    }

    private void printDetails(Exception e) {
        if (e instanceof EntityNotFoundException n) {
            System.out.println("  Деталі: сутність = " + n.getEntityName() + ", id = " + n.getEntityId());
        } else if (e instanceof InsufficientStockException s) {
            System.out.println("  Деталі: товар ID " + s.getProductId() + ", потрібно " + s.getRequested()
                    + ", доступно " + s.getAvailable());
        } else if (e instanceof InvalidInputException i) {
            System.out.println("  Деталі: поле = " + i.getField() + ", значення = " + i.getValue());
        } else if (e instanceof InvalidStatusTransitionException t) {
            System.out.println("  Деталі: з " + t.getFrom() + " у " + t.getTo());
        } else if (e instanceof StorageException st) {
            System.out.println("  Деталі: файл = " + st.getPath());
        }
    }

    private void demoCorruptedFile() {
        System.out.println();
        System.out.println(">>> 8. StorageException: читання пошкодженого файлу даних");
        Path temp = null;
        try {
            temp = Files.createTempFile("shop-demo", ".ser");
            Files.writeString(temp, "це не серіалізовані дані");
            DataStorage.load(temp);
            System.out.println("Виняток не виник");
        } catch (StorageException e) {
            System.out.println("Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
            printDetails(e);
            AppLogger.error("Пошкоджений файл даних", e);
        } catch (IOException e) {
            reportError(e);
        } finally {
            System.out.println("(finally) видалення тимчасового файлу");
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException e) {
                    AppLogger.error("Не вдалося видалити тимчасовий файл", e);
                }
            }
        }
    }

    private void demonstrateGenerics() {
        System.out.println();
        System.out.println("===== УЗАГАЛЬНЕНІ РЕПОЗИТОРІЇ ТА Optional =====");
        Repository<Product, Integer> products = data.getCatalog().getRepository();
        Repository<Invoice, Integer> invoices = data.getInvoices();
        System.out.println("Repository<Product, Integer>: " + products.count() + " шт.");
        System.out.println("Repository<Invoice, Integer>: " + invoices.count() + " шт.");
        System.out.println("findById(1) -> " + products.findById(1).map(Product::getName).orElse("не знайдено"));
        System.out.println("findById(9999) -> " + products.findById(9999).map(Product::getName).orElse("не знайдено"));
        System.out.println("Рахунок №1 -> " + invoices.findById(1).map(Invoice::toString).orElse("відсутній"));
        invoices.findById(999).ifPresentOrElse(
                inv -> System.out.println("Знайдено " + inv),
                () -> System.out.println("Рахунок №999 відсутній, ifPresentOrElse виконав альтернативну гілку"));
        try {
            Product p = products.getById(2);
            System.out.println("getById(2) -> " + p.getName());
        } catch (EntityNotFoundException e) {
            reportError(e);
        }

        StatsVisitor partition = new StatsVisitor();
        for (Product p : products.findAll()) {
            p.accept(partition);
        }
        List<Electronics> electronics = new ArrayList<>(partition.electronics());
        List<Clothing> clothing = new ArrayList<>(partition.clothing());
        List<Book> books = new ArrayList<>(partition.books());

        System.out.println();
        System.out.println("===== WILDCARD: ? extends Product =====");
        System.out.println(String.format("Вартість залишків електроніки: %.2f", GenericUtils.totalStockValue(electronics)));
        System.out.println(String.format("Вартість залишків одягу:       %.2f", GenericUtils.totalStockValue(clothing)));
        System.out.println(String.format("Вартість залишків книг:        %.2f", GenericUtils.totalStockValue(books)));
        System.out.println("Найдорожча електроніка: "
                + GenericUtils.mostExpensive(electronics).map(Electronics::getName).orElse("немає"));
        System.out.println("Найдорожчий одяг: "
                + GenericUtils.mostExpensive(clothing).map(c -> c.getName() + " (розмір " + c.getSize() + ")").orElse("немає"));
        System.out.println("Найдорожча книга: "
                + GenericUtils.mostExpensive(books).map(b -> b.getName() + " (" + b.getAuthor() + ")").orElse("немає"));
        System.out.println("Найдорожчий товар серед порожнього списку: "
                + GenericUtils.mostExpensive(new ArrayList<Book>()).map(Book::getName).orElse("немає"));

        GenericUtils.sortByPrice(electronics);
        System.out.println("Електроніка за зростанням ціни:");
        for (Electronics e : electronics) {
            System.out.println("  " + e.getName() + " - " + e.getPrice());
        }

        System.out.println();
        System.out.println("===== WILDCARD: ? super T =====");
        List<Product> expensive = new ArrayList<>();
        List<Object> mixed = new ArrayList<>();
        int fromElectronics = GenericUtils.copyMatching(electronics, expensive, p -> p.getPrice() > 10000);
        int fromClothing = GenericUtils.copyMatching(clothing, expensive, c -> c.getPrice() > 1000);
        int fromBooks = GenericUtils.copyMatching(books, mixed, b -> b.getPrice() < 300);
        System.out.println("У List<Product> скопійовано: електроніка " + fromElectronics + ", одяг " + fromClothing);
        expensive.forEach(p -> System.out.println("  " + p.getName()));
        System.out.println("У List<Object> скопійовано книг: " + fromBooks);
        mixed.forEach(o -> System.out.println("  " + o.getClass().getSimpleName() + ": " + ((Product) o).getName()));
    }

    private void importProducts() {
        String path = readLine("Шлях до CSV-файлу (порожньо - вбудований приклад): ");
        String text;
        try {
            text = path.isBlank() ? ProductImporter.SAMPLE : DataStorage.readText(Path.of(path.trim()));
        } catch (StorageException e) {
            reportError(e);
            return;
        } catch (InvalidPathException e) {
            reportError(new InvalidInputException("шлях", path, "Некоректний шлях до файлу: " + path));
            return;
        }
        if (path.isBlank()) {
            System.out.println("Використано вбудований приклад:");
            System.out.println(text);
        }
        ImportResult result = ProductImporter.parse(text, data.getCatalog());
        System.out.println("Оброблено рядків: " + result.processed()
                + ", імпортовано: " + result.imported().size()
                + ", з помилками: " + result.errors().size());
        actions.log("Імпорт CSV: імпортовано " + result.imported().size() + ", помилок " + result.errors().size());
        if (!result.imported().isEmpty()) {
            System.out.println("Імпортовані товари:");
            printHeader();
            result.imported().forEach(System.out::println);
            save();
        }
        for (String error : result.errors()) {
            System.out.println("Помилка: " + error);
            AppLogger.error("Імпорт CSV: " + error, null);
        }
    }

    private void findBySku() {
        String raw = readLine("Артикул (наприклад ELE-0001): ");
        try {
            String sku = Validator.SKU.require(raw);
            Matcher matcher = Validator.SKU.matcher(sku);
            if (matcher.matches()) {
                System.out.println("Префікс категорії: " + matcher.group(1) + ", номер: " + Integer.parseInt(matcher.group(2)));
            }
            data.getCatalog().findBySku(sku).ifPresentOrElse(
                    product -> {
                        recent.view(product);
                        printHeader();
                        System.out.println(product);
                    },
                    () -> System.out.println("Товар з артикулом " + sku + " не знайдено"));
        } catch (InvalidInputException e) {
            reportError(e);
        }
    }

    private void exportReport() {
        List<ExportStrategy> strategies = ExportStrategies.all();
        for (int i = 0; i < strategies.size(); i++) {
            System.out.println((i + 1) + ". " + strategies.get(i).name() + " (." + strategies.get(i).extension() + ")");
        }
        int choice = readInt("Формат експорту (0 - скасувати): ");
        if (choice < 1 || choice > strategies.size()) {
            return;
        }
        ExportStrategy strategy = strategies.get(choice - 1);
        Path file = Path.of("reports", "inventory." + strategy.extension());
        try {
            ReportExporter.exportWithStrategy(strategy, data.getCatalog().getAll(), file);
            System.out.println();
            System.out.println("Звіт також збережено у файл: " + file);
            actions.log("Експорт звіту (" + strategy.name() + ") у " + file);
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void demonstrateValidation() {
        System.out.println();
        System.out.println("===== ДЕМОНСТРАЦІЯ РЕГУЛЯРНИХ ВИРАЗІВ =====");
        validationCase(Validator.EMAIL, "ivan.petrenko@example.com", "olena_k+shop@mail.ua",
                "ivan@@example.com", "no-at-sign.com", "user@domain");
        validationCase(Validator.PHONE, "+380501234567", "0671234567", "+38 (050) 123-45-67",
                "12345", "+3805012345");
        validationCase(Validator.SKU, "ELE-0001", "bok-0007", "XYZ-0001", "ELE-1", "CLO0003");
        validationCase(Validator.CUSTOMER_NAME, "Іван Петренко", "Марія Коваль-Шевченко",
                "іван петренко", "Ivan", "Іван 123");
        validationCase(Validator.PRICE, "8999,50", "450", "-5", "12.345", "abc");
    }

    private void validationCase(Validator validator, String... inputs) {
        System.out.println();
        System.out.println(validator.getLabel() + ": " + validator.getRegex());
        System.out.println("  Логіка: " + validator.getExplanation());
        for (String input : inputs) {
            boolean valid = validator.isValid(input);
            String normalized = validator.normalize(input);
            String note = valid && !normalized.equals(input) ? " (нормалізовано: " + normalized + ")" : "";
            System.out.println(String.format("  %-28s -> %s%s", "\"" + input + "\"",
                    valid ? "КОРЕКТНО" : "НЕКОРЕКТНО", note));
        }
    }

    private void runBenchmark() {
        String text = readLine("Кількість ітерацій (порожньо - 100000, максимум 500000): ");
        try {
            int iterations = text.isBlank() ? 100000 : Parsers.parseInt("ітерації", text);
            if (iterations <= 0 || iterations > 500000) {
                throw new InvalidInputException("ітерації", iterations, "Кількість ітерацій має бути від 1 до 500000");
            }
            System.out.println("Виконується тест, зачекайте...");
            List<BenchmarkResult> results = StringBenchmark.run(iterations);
            System.out.println();
            System.out.println(String.format("%-16s %12s %14s %12s", "Спосіб", "Ітерацій", "Час, мс", "Довжина"));
            System.out.println("-".repeat(58));
            for (BenchmarkResult r : results) {
                System.out.println(String.format("%-16s %12d %14.2f %12d", r.method(), r.iterations(), r.millis(), r.length()));
            }
            System.out.println();
            System.out.println(StringBenchmark.conclusion(results));
        } catch (InvalidInputException e) {
            reportError(e);
        }
    }

    private boolean authorize(String action) {
        try {
            admin.authorize(action);
            actions.log("Авторизація адміністратора: успішно (" + action + ")");
            return true;
        } catch (AuthorizationException | StorageException e) {
            actions.log("Авторизація адміністратора: відмова (" + action + ")");
            reportError(e);
            return false;
        }
    }

    private void replaceData(ShopData loaded) {
        this.data = loaded;
        cart.clear();
        history.clear();
        wireObservers();
        save();
    }

    private void saveAllFormats() throws StorageException {
        FileManager.ensureDirectory(AppPaths.DATA_DIR);
        DataStorage.save(data, AppPaths.SER_FILE);
        TextStorage.save(data, AppPaths.PRODUCTS_TXT, AppPaths.INVOICES_TXT);
        BinaryStorage.save(data, AppPaths.BINARY_FILE);
    }

    private void printFileInfo(Path path) throws StorageException {
        FileInfo info = FileManager.describe(path);
        if (!info.exists()) {
            System.out.println("  " + path + " - не існує");
        } else if (info.directory()) {
            System.out.println("  " + path + " - директорія, змінено " + info.modified().orElseThrow());
        } else {
            System.out.println(String.format("  %-28s - %8d байт, змінено %s", path, info.size(), info.modified().orElseThrow()));
        }
    }

    private void filesMenu() {
        boolean back = false;
        while (!back) {
            System.out.println();
            System.out.println("----- ФАЙЛИ, ФОРМАТИ ТА РЕЗЕРВНІ КОПІЇ -----");
            System.out.println("1. Зберегти у текстовий формат (BufferedWriter)");
            System.out.println("2. Завантажити з текстового формату (потрібен пароль)");
            System.out.println("3. Зберегти у бінарний формат (DataOutputStream)");
            System.out.println("4. Завантажити з бінарного формату (потрібен пароль)");
            System.out.println("5. Відомості про файли та директорії");
            System.out.println("6. Створити ZIP-резервну копію");
            System.out.println("7. Відновити з ZIP-копії (потрібен пароль)");
            System.out.println("8. Видалити застарілі резервні копії та журнали (потрібен пароль)");
            System.out.println("9. Останні записи журналу дій");
            System.out.println("10. Змінити пароль адміністратора (потрібен пароль)");
            System.out.println("0. Назад");
            int choice = readInt("Ваш вибір: ");
            actions.log("Файлове меню: пункт " + choice);
            switch (choice) {
                case 1 -> saveText();
                case 2 -> loadText();
                case 3 -> saveBinary();
                case 4 -> loadBinary();
                case 5 -> showFileInfo();
                case 6 -> createBackup();
                case 7 -> restoreBackup();
                case 8 -> cleanupFiles();
                case 9 -> showLog();
                case 10 -> changePassword();
                case 0 -> back = true;
                default -> System.out.println("Невірний пункт меню");
            }
        }
    }

    private void saveText() {
        try {
            FileManager.ensureDirectory(AppPaths.DATA_DIR);
            TextStorage.save(data, AppPaths.PRODUCTS_TXT, AppPaths.INVOICES_TXT);
            System.out.println("Збережено у текстовому форматі:");
            printFileInfo(AppPaths.PRODUCTS_TXT);
            printFileInfo(AppPaths.INVOICES_TXT);
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void loadText() {
        if (!authorize("завантаження з текстового формату")) {
            return;
        }
        try {
            ShopData loaded = new TextLoader(AppPaths.PRODUCTS_TXT, AppPaths.INVOICES_TXT).load();
            replaceData(loaded);
            actions.log("Дані завантажено з текстового формату");
            System.out.println("Дані завантажено. " + data.fingerprint());
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void saveBinary() {
        try {
            FileManager.ensureDirectory(AppPaths.DATA_DIR);
            BinaryStorage.save(data, AppPaths.BINARY_FILE);
            System.out.println("Збережено у бінарному форматі:");
            printFileInfo(AppPaths.BINARY_FILE);
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void loadBinary() {
        if (!authorize("завантаження з бінарного формату")) {
            return;
        }
        try {
            ShopData loaded = new BinaryLoader(AppPaths.BINARY_FILE).load();
            replaceData(loaded);
            actions.log("Дані завантажено з бінарного формату");
            System.out.println("Дані завантажено. " + data.fingerprint());
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void showFileInfo() {
        try {
            System.out.println("Директорії:");
            for (Path dir : List.of(AppPaths.DATA_DIR, AppPaths.BACKUP_DIR, AppPaths.LOG_DIR, AppPaths.INVOICE_DIR)) {
                printFileInfo(dir);
            }
            System.out.println("Файли даних:");
            for (Path file : List.of(AppPaths.SER_FILE, AppPaths.PRODUCTS_TXT, AppPaths.INVOICES_TXT,
                    AppPaths.BINARY_FILE, AppPaths.ADMIN_FILE)) {
                printFileInfo(file);
            }
            System.out.println("Резервні копії:");
            for (Path zip : FileManager.listNewestFirst(AppPaths.BACKUP_DIR, "backup_*.zip")) {
                printFileInfo(zip);
            }
            System.out.println("Журнали дій:");
            for (Path log : FileManager.listNewestFirst(AppPaths.LOG_DIR, "actions_*.log")) {
                printFileInfo(log);
            }
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void createBackup() {
        try {
            saveAllFormats();
            Path zip = BackupService.createBackup(AppPaths.DATA_DIR, AppPaths.BACKUP_DIR);
            actions.log("Створено резервну копію " + zip.getFileName());
            System.out.println("Резервну копію створено:");
            printFileInfo(zip);
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void restoreBackup() {
        if (!authorize("відновлення з резервної копії")) {
            return;
        }
        try {
            List<Path> backups = FileManager.listNewestFirst(AppPaths.BACKUP_DIR, "backup_*.zip");
            if (backups.isEmpty()) {
                System.out.println("Резервних копій немає");
                return;
            }
            for (int i = 0; i < backups.size(); i++) {
                System.out.println((i + 1) + ". " + backups.get(i).getFileName()
                        + " (" + FileManager.size(backups.get(i)) + " байт)");
            }
            int choice = readInt("Номер копії (0 - скасувати): ");
            if (choice < 1 || choice > backups.size()) {
                return;
            }
            Path zip = backups.get(choice - 1);
            List<String> restored = BackupService.restore(zip, AppPaths.DATA_DIR);
            System.out.println("Відновлено файли: " + restored);
            ShopData loaded = new SerializedLoader(AppPaths.SER_FILE).load();
            replaceData(loaded);
            actions.log("Дані відновлено з копії " + zip.getFileName());
            System.out.println("Дані відновлено. " + data.fingerprint());
        } catch (ShopException e) {
            reportError(e);
        }
    }

    private void cleanupFiles() {
        if (!authorize("видалення застарілих файлів")) {
            return;
        }
        String text = readLine("Видалити файли старші за N днів (порожньо - 30): ");
        try {
            int days = text.isBlank() ? 30 : Parsers.parseInt("дні", text);
            if (days < 0) {
                throw new InvalidInputException("дні", days, "Кількість днів не може бути від'ємною");
            }
            Duration age = Duration.ofDays(days);
            List<Path> deleted = new ArrayList<>(FileManager.deleteOlderThan(AppPaths.BACKUP_DIR, "backup_*.zip", age));
            deleted.addAll(FileManager.deleteOlderThan(AppPaths.LOG_DIR, "actions_*.log", age));
            actions.log("Видалено застарілих файлів: " + deleted.size());
            System.out.println("Видалено файлів: " + deleted.size());
            deleted.forEach(path -> System.out.println("  " + path));
        } catch (StorageException | InvalidInputException e) {
            reportError(e);
        }
    }

    private void showLog() {
        System.out.println("Поточний файл журналу: " + actions.currentFile());
        List<String> lines = actions.lastLines(15);
        if (lines.isEmpty()) {
            System.out.println("Журнал порожній");
        }
        lines.forEach(line -> System.out.println("  " + line));
    }

    private void changePassword() {
        if (!authorize("зміна пароля")) {
            return;
        }
        try {
            admin.changePassword();
            actions.log("Пароль адміністратора змінено");
        } catch (AuthorizationException | StorageException e) {
            reportError(e);
        }
    }

    private void compareState(String title, ShopData loaded, String expected) {
        boolean same = loaded.fingerprint().equals(expected);
        System.out.println(String.format("  %-34s %s", title, same ? "дані збігаються" : "ДАНІ НЕ ЗБІГАЮТЬСЯ"));
    }

    private void demonstratePersistence() {
        System.out.println();
        System.out.println("===== ЗБЕРЕЖЕННЯ, УМОВНИЙ ПЕРЕЗАПУСК І ЗАВАНТАЖЕННЯ =====");
        List<Path> temporary = new ArrayList<>();
        try {
            String original = data.fingerprint();
            System.out.println("Поточний стан: " + original);
            saveAllFormats();
            System.out.println();
            System.out.println("1. Дані збережено у три формати (перевірка існування та розміру через Files):");
            for (Path path : List.of(AppPaths.SER_FILE, AppPaths.PRODUCTS_TXT, AppPaths.INVOICES_TXT, AppPaths.BINARY_FILE)) {
                printFileInfo(path);
            }
            System.out.println();
            System.out.println("2. Умовний перезапуск: стан у пам'яті порожній -> " + new ShopData().fingerprint());
            System.out.println("   Завантаження з файлів і порівняння з початковим станом:");
            compareState("shop.ser (ObjectInputStream)", new SerializedLoader(AppPaths.SER_FILE).load(), original);
            compareState("текст (BufferedReader)", new TextLoader(AppPaths.PRODUCTS_TXT, AppPaths.INVOICES_TXT).load(), original);
            compareState("бінарний (DataInputStream)", new BinaryLoader(AppPaths.BINARY_FILE).load(), original);
            System.out.println();
            System.out.println("3. ZIP-резервна копія та відновлення:");
            Path zip = BackupService.createBackup(AppPaths.DATA_DIR, AppPaths.BACKUP_DIR);
            printFileInfo(zip);
            Path restoreDir = Files.createTempDirectory("shop-restore");
            temporary.add(restoreDir);
            List<String> restored = BackupService.restore(zip, restoreDir);
            System.out.println("  Відновлено у тимчасову директорію: " + restored);
            compareState("ZIP -> shop.ser", new SerializedLoader(restoreDir.resolve("shop.ser")).load(), original);
            compareState("ZIP -> shop.dat", new BinaryLoader(restoreDir.resolve("shop.dat")).load(), original);
            System.out.println();
            System.out.println("4. Видалення застарілих файлів (тимчасова директорія):");
            Path cleanupDir = Files.createTempDirectory("shop-cleanup");
            temporary.add(cleanupDir);
            createAgedFile(cleanupDir.resolve("backup_old_60d.zip"), 60);
            createAgedFile(cleanupDir.resolve("backup_old_45d.zip"), 45);
            createAgedFile(cleanupDir.resolve("backup_new_10d.zip"), 10);
            System.out.println("  До очищення: " + FileManager.listNewestFirst(cleanupDir, "backup_*.zip").size() + " файли");
            List<Path> deleted = FileManager.deleteOlderThan(cleanupDir, "backup_*.zip", Duration.ofDays(30));
            deleted.forEach(path -> System.out.println("  Видалено: " + path.getFileName()));
            System.out.println("  Залишилось: " + FileManager.listNewestFirst(cleanupDir, "backup_*.zip").size() + " файл");
            actions.log("Демонстрація збереження та відновлення виконана");
        } catch (ShopException | IOException e) {
            reportError(e);
        } finally {
            for (Path path : temporary) {
                try {
                    FileManager.deleteRecursively(path);
                } catch (StorageException e) {
                    reportError(e);
                }
            }
        }
    }

    private void createAgedFile(Path file, int ageDays) throws IOException {
        Files.writeString(file, "demo");
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(Duration.ofDays(ageDays))));
    }

    private void demonstrateLogRotation() {
        System.out.println();
        System.out.println("===== РОТАЦІЯ ЖУРНАЛУ: НОВИЙ ФАЙЛ КОЖНІ 5 РЯДКІВ =====");
        Path temp = null;
        try {
            temp = Files.createTempDirectory("shop-log-demo");
            try (ActionLogger demo = new ActionLogger(temp, 5)) {
                for (int i = 1; i <= 12; i++) {
                    demo.log("Демонстраційна дія " + i);
                }
            }
            List<Path> files = new ArrayList<>(FileManager.listNewestFirst(temp, "actions_*.log"));
            files.sort(Comparator.comparing(path -> path.getFileName().toString()));
            for (Path file : files) {
                System.out.println(file.getFileName() + " - " + FileManager.size(file) + " байт");
            }
            try (ActionLogger again = new ActionLogger(temp, 5)) {
                again.log("Дія після повторного відкриття журналу");
                System.out.println("Після повторного відкриття запис продовжено у файлі " + again.currentFile().getFileName());
                again.lastLines(3).forEach(line -> System.out.println("  " + line));
            }
            actions.log("Демонстрація ротації журналу виконана");
        } catch (ShopException | IOException e) {
            reportError(e);
        } finally {
            if (temp != null) {
                try {
                    FileManager.deleteRecursively(temp);
                } catch (StorageException e) {
                    reportError(e);
                }
            }
        }
    }

    private void collectionsMenu() {
        boolean back = false;
        while (!back) {
            System.out.println();
            System.out.println("----- КОЛЕКЦІЇ, СОРТУВАННЯ, ДЕРЕВО ТА БЕНЧМАРК -----");
            System.out.println("1. Групування товарів за категоріями (Map)");
            System.out.println("2. Унікальні покупці та суми покупок (Set, Map)");
            System.out.println("3. Рахунки за статусами (EnumMap)");
            System.out.println("4. Нещодавно переглянуті товари (Deque)");
            System.out.println("5. Черга обробки замовлень (Queue)");
            System.out.println("6. Сортування каталогу (Comparable і Comparator)");
            System.out.println("7. Ціновий діапазон і найближчий товар (NavigableMap)");
            System.out.println("8. Власний ітератор: for-each, remove, fail-fast");
            System.out.println("9. Бінарне дерево пошуку товарів (власна реалізація)");
            System.out.println("10. Бенчмарк ArrayList і LinkedList");
            System.out.println("0. Назад");
            int choice = readInt("Ваш вибір: ");
            actions.log("Меню колекцій: пункт " + choice);
            switch (choice) {
                case 1 -> showGroups();
                case 2 -> showCustomers();
                case 3 -> showStatusCounts();
                case 4 -> showRecent();
                case 5 -> processQueue();
                case 6 -> sortingDemo();
                case 7 -> priceRangeDemo();
                case 8 -> iteratorDemo();
                case 9 -> treeDemo();
                case 10 -> listBenchmark();
                case 0 -> back = true;
                default -> System.out.println("Невірний пункт меню");
            }
        }
    }

    private void showGroups() {
        Map<String, List<Product>> groups = ShopAnalytics.groupByCategory(data.getCatalog().getAll());
        System.out.println();
        for (Map.Entry<String, List<Product>> entry : groups.entrySet()) {
            System.out.println(entry.getKey() + " (" + entry.getValue().size() + "):");
            for (Product p : entry.getValue()) {
                System.out.println(String.format("  %-9s %-26s %10.2f", p.getSku(), p.getName(), p.getPrice()));
            }
        }
    }

    private void showCustomers() {
        List<Invoice> invoices = data.getInvoices().findAll();
        if (invoices.isEmpty()) {
            System.out.println("Рахунків ще немає");
            return;
        }
        NavigableSet<String> customers = ShopAnalytics.uniqueCustomers(invoices);
        System.out.println();
        System.out.println("Рахунків: " + invoices.size() + ", унікальних покупців: " + customers.size());
        System.out.println("Перший за алфавітом: " + customers.first() + ", останній: " + customers.last());
        Map<String, Double> totals = ShopAnalytics.totalsByCustomer(invoices);
        for (Map.Entry<String, Double> entry : totals.entrySet()) {
            System.out.println(String.format("  %-24s %12.2f", entry.getKey(), entry.getValue()));
        }
    }

    private void showStatusCounts() {
        System.out.println();
        for (Map.Entry<OrderStatus, Integer> entry : ShopAnalytics.countByStatus(data.getInvoices().findAll()).entrySet()) {
            System.out.println(String.format("  %-12s %d", entry.getKey().getLabel(), entry.getValue()));
        }
    }

    private void showRecent() {
        System.out.println();
        if (recent.size() == 0) {
            System.out.println("Ви ще не переглядали товарів");
            return;
        }
        System.out.println("Нещодавно переглянуті (від останнього, максимум 5):");
        for (Product p : recent.asList()) {
            System.out.println("  " + p.getSku() + " " + p.getName());
        }
    }

    private void processQueue() {
        OrderQueue queue = new OrderQueue(data.getInvoices().findAll());
        System.out.println();
        if (queue.size() == 0) {
            System.out.println("Черга порожня: нових замовлень немає");
            return;
        }
        System.out.println("Черга нових замовлень (першим обробляється найстаріше):");
        int position = 1;
        for (Invoice invoice : queue.asList()) {
            System.out.println("  " + position++ + ". " + invoice);
        }
        System.out.println("1. Обробити наступне замовлення");
        System.out.println("2. Обробити всі замовлення");
        System.out.println("0. Назад");
        int choice = readInt("Ваш вибір: ");
        if (choice != 1 && choice != 2) {
            return;
        }
        Optional<PaymentStrategy> payment = choosePayment();
        if (payment.isEmpty()) {
            return;
        }
        if (choice == 1) {
            queue.poll().ifPresent(invoice -> payInvoice(invoice, payment.get()));
        } else {
            while (queue.size() > 0) {
                queue.poll().ifPresent(invoice -> payInvoice(invoice, payment.get()));
            }
        }
    }

    private void payInvoice(Invoice invoice, PaymentStrategy strategy) {
        try {
            new PayChange(strategy).execute(invoice, mediator);
            System.out.println("Оброблено: " + invoice);
        } catch (InvalidStatusTransitionException e) {
            reportError(e);
        }
    }

    private void sortingDemo() {
        List<Product> products = data.getCatalog().getAll();
        if (products.isEmpty()) {
            System.out.println("Каталог порожній");
            return;
        }
        System.out.println();
        System.out.println("Один і той самий список (" + products.size() + " товарів) у різному порядку:");
        for (ProductSort sort : ProductSort.values()) {
            System.out.println();
            System.out.println(sort.ordinal() + 1 + ". " + sort.getLabel());
            for (Product p : sort.sorted(products)) {
                System.out.println(String.format("   %-9s %-26s %-12s %10.2f %5d",
                        p.getSku(), p.getName(), p.getCategory(), p.getPrice(), p.getStock()));
            }
        }
        int choice = readInt("Показати каталог у вибраному порядку (1-" + ProductSort.values().length + ", 0 - ні): ");
        if (choice >= 1 && choice <= ProductSort.values().length) {
            ProductSort sort = ProductSort.values()[choice - 1];
            browse(() -> sort.sorted(data.getCatalog().getAll()));
        }
    }

    private void priceRangeDemo() {
        PriceIndex index = new PriceIndex(data.getCatalog().getAll());
        if (index.isEmpty()) {
            System.out.println("Каталог порожній");
            return;
        }
        try {
            double min = Parsers.parseDouble("мінімальна ціна", readLine("Мінімальна ціна: "));
            double max = Parsers.parseDouble("максимальна ціна", readLine("Максимальна ціна: "));
            double target = Parsers.parseDouble("цільова ціна", readLine("Цільова ціна для пошуку найближчого: "));
            if (max < min) {
                throw new InvalidInputException("максимальна ціна", max, "Максимальна ціна менша за мінімальну");
            }
            System.out.println();
            System.out.println("Найдешевший: " + describe(index.cheapest()));
            System.out.println("Найдорожчий: " + describe(index.mostExpensive()));
            List<Product> range = index.range(min, max);
            System.out.println("Товари у діапазоні " + min + " - " + max + " (subMap): " + range.size());
            for (Product p : range) {
                System.out.println(String.format("  %-9s %-26s %10.2f", p.getSku(), p.getName(), p.getPrice()));
            }
            System.out.println("Найближчий до " + target + ": " + describe(index.closestTo(target)));
            System.out.println("Найдешевший, не менше " + target + " (ceiling): " + describe(index.cheapestAtLeast(target)));
            System.out.println("Найдорожчий, не більше " + target + " (floor): " + describe(index.mostExpensiveAtMost(target)));
            System.out.println("Товарів дешевших за " + target + " (headMap): " + index.countBelow(target));
        } catch (InvalidInputException e) {
            reportError(e);
        }
    }

    private String describe(Optional<Product> product) {
        return product.map(p -> p.getSku() + " " + p.getName() + " (" + p.getPrice() + ")").orElse("немає");
    }

    private void iteratorDemo() {
        System.out.println();
        System.out.println("For-each по каталогу (власний Iterable та Iterator):");
        int count = 0;
        for (Product p : data.getCatalog()) {
            count++;
            System.out.println("  " + count + ". " + p.getSku() + " " + p.getName());
        }
        Catalog copy = data.getCatalog().copy();
        System.out.println();
        System.out.println("Видалення через Iterator.remove() у копії каталогу: товари дешевші за 500 грн");
        Iterator<Product> iterator = copy.iterator();
        while (iterator.hasNext()) {
            Product p = iterator.next();
            if (p.getPrice() < 500) {
                iterator.remove();
                System.out.println("  видалено " + p.getSku() + " " + p.getName() + " (" + p.getPrice() + ")");
            }
        }
        System.out.println("Залишилось у копії: " + copy.size() + ", в оригіналі: " + data.getCatalog().size());
        System.out.println();
        System.out.println("Зміна колекції під час for-each (fail-fast):");
        try {
            for (Product p : copy) {
                copy.remove(p.getId());
                System.out.println("  видалено " + p.getSku() + " прямо під час обходу");
            }
        } catch (ConcurrentModificationException e) {
            System.out.println("Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
            AppLogger.error("Демонстрація fail-fast ітератора", e);
        }
    }

    private void treeDemo() {
        List<Product> products = data.getCatalog().getAll();
        if (products.isEmpty()) {
            System.out.println("Каталог порожній");
            return;
        }
        BinarySearchTree<Product> tree = new BinarySearchTree<>(ProductComparators.BY_PRICE);
        for (Product p : products) {
            tree.insert(p);
        }
        System.out.println();
        System.out.println("Власне бінарне дерево пошуку товарів, ключ - ціна (за збігу - артикул)");
        System.out.println("Елементів: " + tree.size() + ", висота: " + tree.height());
        System.out.println("Мінімум: " + describe(tree.min()));
        System.out.println("Максимум: " + describe(tree.max()));
        System.out.println();
        System.out.println("In-order (for-each, за зростанням ціни):");
        for (Product p : tree) {
            System.out.println(String.format("  %-9s %-26s %10.2f", p.getSku(), p.getName(), p.getPrice()));
        }
        System.out.println();
        System.out.println("Pre-order (корінь, ліве, праве): " + joinSkus(tree.preOrder()));
        System.out.println("Post-order (ліве, праве, корінь): " + joinSkus(tree.postOrder()));
        System.out.println();
        System.out.println("Структура дерева (праве піддерево зверху, відступ - глибина):");
        System.out.print(tree.toTreeString(p -> p.getSku() + " " + p.getPrice()));
        Product probe = products.get(products.size() - 1);
        System.out.println();
        System.out.println("contains(" + probe.getSku() + "): " + tree.contains(probe));
        tree.rootValue().ifPresent(root -> {
            boolean removed = tree.remove(root);
            System.out.println("Видалено корінь " + root.getSku() + ": " + removed + ", елементів: " + tree.size()
                    + ", висота: " + tree.height());
            System.out.println("contains(" + root.getSku() + "): " + tree.contains(root));
        });
        System.out.println("In-order після видалення: " + joinSkus(tree.inOrder()));
        System.out.println("Новий корінь: " + describe(tree.rootValue()));
        actions.log("Демонстрація бінарного дерева пошуку виконана");
    }

    private String joinSkus(List<Product> products) {
        StringBuilder sb = new StringBuilder();
        for (Product p : products) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(p.getSku());
        }
        return sb.toString();
    }

    private void listBenchmark() {
        String text = readLine("Початковий розмір списку (порожньо - 50000, максимум 300000): ");
        try {
            int size = text.isBlank() ? 50000 : Parsers.parseInt("розмір", text);
            if (size < 10 || size > 300000) {
                throw new InvalidInputException("розмір", size, "Розмір має бути від 10 до 300000");
            }
            System.out.println("Виконується тест, зачекайте...");
            List<ListBenchResult> results = ListBenchmark.run(size);
            System.out.println();
            System.out.println("Початковий розмір: " + size + ", операцій кожного виду: " + results.get(0).operations());
            System.out.println(String.format("%-12s %-40s %12s", "Список", "Операція", "Час, мс"));
            System.out.println("-".repeat(66));
            for (ListBenchResult r : results) {
                System.out.println(String.format("%-12s %-40s %12.2f", r.list(), r.operation(), r.millis()));
            }
            System.out.println();
            System.out.println(ListBenchmark.conclusion(results));
        } catch (InvalidInputException e) {
            reportError(e);
        }
    }

    private void patternsMenu() {
        boolean back = false;
        while (!back) {
            System.out.println();
            System.out.println("----- ШАБЛОНИ ПРОЄКТУВАННЯ -----");
            System.out.println("1. Фабричний метод: створення товарів різних категорій");
            System.out.println("2. Абстрактна фабрика: той самий кошик для різних типів покупців");
            System.out.println("3. Будівельник: товари та рахунок-фактура");
            System.out.println("4. Прототип: створення товару за шаблоном");
            System.out.println("5. Одинак: налаштування та перевірка потокобезпеки");
            System.out.println("6. Змінити ставку ПДВ (налаштування-одинак)");
            System.out.println("0. Назад");
            int choice = readInt("Ваш вибір: ");
            actions.log("Меню шаблонів: пункт " + choice);
            switch (choice) {
                case 1 -> demonstrateFactoryMethod();
                case 2 -> demonstrateAbstractFactory();
                case 3 -> demonstrateBuilder();
                case 4 -> demonstratePrototype();
                case 5 -> demonstrateSingleton();
                case 6 -> changeVatRate();
                case 0 -> back = true;
                default -> System.out.println("Невірний пункт меню");
            }
        }
    }

    private void demonstrateFactoryMethod() {
        System.out.println();
        System.out.println("Фабричний метод createProduct() викликається через базовий тип ProductCreator:");
        int id = data.getCatalog().peekNextId();
        for (ProductCreator creator : ProductCreators.all()) {
            Product product = creator.createProduct(id, "Демо-товар " + creator.getCategoryName(), 100.0, 3,
                    creator.getSpecificExample());
            System.out.println(String.format("  %-18s -> %-12s артикул %-9s %s: %s",
                    creator.getClass().getSimpleName(), product.getClass().getSimpleName(), product.getSku(),
                    creator.getSpecificLabel(), product.getSpecificValue()));
        }
        System.out.println();
        System.out.println("Некоректні дані: творець повідомляє про помилку, нічого не створюється:");
        try {
            ProductCreators.forPrefix("ELE").createProduct(id, "Телевізор", 5000, 1, "багато");
        } catch (InvalidInputException e) {
            System.out.println("  Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        try {
            ProductCreators.forAlias("toys");
        } catch (InvalidInputException e) {
            System.out.println("  Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void demonstrateAbstractFactory() {
        Optional<Product> bulk = data.getCatalog().findFirst(p -> p.getStock() >= 10);
        Optional<Product> second = data.getCatalog().findFirst(p -> p.getStock() >= 2 && bulk.isPresent() && !p.equals(bulk.get()));
        if (bulk.isEmpty() || second.isEmpty()) {
            System.out.println("Для демонстрації потрібні принаймні два товари із залишком (10 і 2 шт.)");
            return;
        }
        try {
            Cart demo = new Cart();
            demo.add(bulk.get(), 10);
            demo.add(second.get(), 2);
            System.out.println();
            System.out.println("Кошик: " + bulk.get().getName() + " x10, " + second.get().getName() + " x2");
            for (CustomerType type : CustomerType.values()) {
                ShopFactory factory = type.createFactory();
                demo.setCustomerType(type);
                System.out.println();
                System.out.println(type.getLabel() + " покупець: " + factory.name() + ", документ: \""
                        + factory.createInvoiceStyle().title() + "\"");
                for (CartItem item : demo.getItems()) {
                    System.out.println(String.format("  %-24s знижка %4.0f%%  ціна %10.2f  доставка %7.2f  сума %11.2f",
                            item.getProduct().getName(), item.getDiscountRate() * 100, item.getUnitPrice(),
                            item.getShipping(), item.getSubtotal()));
                }
                System.out.println(String.format("  Разом без ПДВ: %.2f", demo.getTotal()));
            }
        } catch (InsufficientStockException e) {
            reportError(e);
        }
    }

    private void demonstrateBuilder() {
        System.out.println();
        System.out.println("Будівельники товарів (послідовні виклики, значення за замовчуванням):");
        Electronics electronics = Electronics.builder().id(900).name("Демо-роутер").price(1500).stock(4).build();
        Clothing clothing = Clothing.builder().id(901).name("Демо-шапка").price(300).stock(9).build();
        Book book = Book.builder().id(902).name("Демо-книга").price(120).stock(2).author("Леся Українка").build();
        for (Product p : List.of(electronics, clothing, book)) {
            System.out.println("  " + p.getSku() + " " + p.getName() + " | " + p.getSpecificLabel() + ": " + p.getSpecificValue());
        }
        System.out.println("  (гарантія 12 міс. і розмір M - значення за замовчуванням)");
        System.out.println();
        System.out.println("Перевірка обов'язкових полів у build():");
        try {
            Book.builder().id(903).name("Книга без автора").price(100).build();
        } catch (InvalidInputException e) {
            System.out.println("  Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        try {
            Invoice.builder().number(1000).customerName("Іван Петренко").build();
        } catch (InvalidInputException e) {
            System.out.println("  Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        Invoice invoice = Invoice.builder()
                .number(1000)
                .customerName("Марія Коваль")
                .email("maria.koval@example.com")
                .phone("+380671112233")
                .customerType(CustomerType.WHOLESALE)
                .vatRate(0.07)
                .addLine(electronics.getId(), electronics.getName(), 10, electronics.getPrice(), 0.07, 0)
                .addLine(book.getId(), book.getName(), 2, book.getPrice(), 0, 35)
                .build();
        System.out.println();
        System.out.println("Рахунок, зібраний будівельником (не зберігається в магазині):");
        System.out.println(invoice.format());
    }

    private void demonstratePrototype() {
        Catalog catalog = data.getCatalog();
        if (catalog.size() == 0) {
            System.out.println("Каталог порожній");
            return;
        }
        PrototypeRegistry<Product> registry = new PrototypeRegistry<>();
        for (Product p : catalog) {
            registry.register(p.getSku(), p);
        }
        System.out.println("У реєстрі прототипів " + registry.size() + " шаблонів (артикули: " + registry.keys() + ")");
        String sku = readLine("Артикул шаблону (порожньо - перший товар): ").trim().toUpperCase();
        if (sku.isEmpty()) {
            sku = registry.keys().iterator().next();
        }
        String chosen = sku;
        registry.create(chosen).ifPresentOrElse(template -> {
            Product copy = template.copyWithId(catalog.peekNextId());
            copy.setName(template.getName() + " (копія)");
            copy.setStock(0);
            System.out.println();
            System.out.println("Шаблон: " + template.getSku() + " " + template.getName() + ", клас " + template.getClass().getSimpleName());
            System.out.println("Копія:  " + copy.getSku() + " " + copy.getName() + ", клас " + copy.getClass().getSimpleName()
                    + " (клас визначено поліморфно, без instanceof)");
            System.out.println("Деталі скопійовано: " + copy.getSpecificLabel() + " = " + copy.getSpecificValue());
            System.out.println("Різні об'єкти: " + (template != copy) + ", рівні за equals: " + template.equals(copy));
            copy.setPrice(copy.getPrice() + 1);
            System.out.println(String.format("Після зміни ціни копії: шаблон %.2f, копія %.2f", template.getPrice(), copy.getPrice()));
            int choice = readInt("Додати копію в каталог? (1 - так, 0 - ні): ");
            if (choice == 1) {
                catalog.register(copy);
                save();
                actions.log("Створено товар за прототипом: " + copy.getSku() + " з шаблону " + template.getSku());
                System.out.println("Товар додано: " + copy.getSku());
            }
        }, () -> System.out.println("Шаблон з артикулом " + chosen + " не знайдено"));
        Electronics source = Electronics.builder().id(910).name("Демо-прототип").price(1000).stock(1).build();
        PrototypeRegistry<Product> isolated = new PrototypeRegistry<>();
        isolated.register("DEMO", source);
        source.setPrice(2000);
        System.out.println();
        System.out.println(String.format("Реєстр зберігає власну копію: джерело змінено до %.2f, шаблон у реєстрі має ціну %.2f",
                source.getPrice(), isolated.create("DEMO").map(Product::getPrice).orElse(0.0)));
    }

    private void demonstrateSingleton() {
        ShopConfig config = ShopConfig.getInstance();
        System.out.println();
        System.out.println("Поточні налаштування (ShopConfig):");
        System.out.println(String.format("  ПДВ: %.0f%%, розмір сторінки: %d, поріг \"закінчується\": %d, нещодавніх: %d, рядків журналу: %d",
                config.getVatRate() * 100, config.getPageSize(), config.getLowStockThreshold(),
                config.getRecentCapacity(), config.getLogMaxLines()));
        System.out.println("Той самий екземпляр при повторному зверненні: " + (config == ShopConfig.getInstance()));
        int threads = 8;
        int before = ShopConfig.getInstancesCreated();
        ShopConfig.invalidateForDemo();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        Set<Integer> identities = ConcurrentHashMap.newKeySet();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                Callable<Integer> task = () -> {
                    ready.countDown();
                    start.await();
                    int identity = System.identityHashCode(ShopConfig.getInstance());
                    identities.add(identity);
                    return identity;
                };
                futures.add(pool.submit(task));
            }
            ready.await();
            start.countDown();
            for (Future<Integer> future : futures) {
                future.get();
            }
            System.out.println();
            System.out.println("Скидання екземпляра та одночасний перший доступ з " + threads + " потоків:");
            System.out.println("  Різних екземплярів, отриманих потоками: " + identities.size());
            System.out.println("  Конструктор викликано разів: " + (ShopConfig.getInstancesCreated() - before));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AppLogger.error("Перервано демонстрацію одинака", e);
        } catch (ExecutionException e) {
            reportError(e);
        } finally {
            pool.shutdown();
        }
    }

    private void changeVatRate() {
        ShopConfig config = ShopConfig.getInstance();
        String text = readLine(String.format("Нова ставка ПДВ у відсотках (зараз %.0f): ", config.getVatRate() * 100));
        try {
            double percent = Parsers.parseDouble("ПДВ", text);
            config.setVatRate(percent / 100);
            config.save();
            actions.log("Змінено ставку ПДВ на " + percent + "%");
            System.out.println(String.format("Ставку ПДВ змінено на %.0f%%. Вона діє для нових рахунків, старі зберігають свою ставку.", percent));
        } catch (InvalidInputException | StorageException e) {
            reportError(e);
        }
    }

    private void behaviorMenu() {
        boolean back = false;
        while (!back) {
            System.out.println();
            System.out.println("----- ПОВЕДІНКОВІ ШАБЛОНИ -----");
            System.out.println("1. Ланцюжок обов'язків: перевірка замовлення");
            System.out.println("2. Команда: історія дій");
            System.out.println("3. Команда: скасувати останню дію");
            System.out.println("4. Команда: повторити скасовану дію");
            System.out.println("5. Спостерігач: сповіщення та історія цін");
            System.out.println("6. Ітератор: потокобезпечний обхід");
            System.out.println("7. Стан: наявність товару та життєвий цикл замовлення");
            System.out.println("8. Стратегія: способи оплати та формати експорту");
            System.out.println("9. Шаблонний метод: звіти");
            System.out.println("10. Відвідувач: операції над ієрархією товарів");
            System.out.println("11. Посередник: журнал подій");
            System.out.println("0. Назад");
            int choice = readInt("Ваш вибір: ");
            actions.log("Меню поведінкових шаблонів: пункт " + choice);
            switch (choice) {
                case 1 -> demonstrateChain();
                case 2 -> showCommandHistory();
                case 3 -> history.undo().ifPresentOrElse(
                        command -> System.out.println("Скасовано: " + command.description()),
                        () -> System.out.println("Немає дій для скасування"));
                case 4 -> history.redo().ifPresentOrElse(
                        command -> System.out.println("Повторено: " + command.description()),
                        () -> System.out.println("Немає дій для повторення"));
                case 5 -> demonstrateObservers();
                case 6 -> demonstrateThreadSafeIterator();
                case 7 -> demonstrateStates();
                case 8 -> demonstrateStrategies();
                case 9 -> demonstrateTemplates();
                case 10 -> demonstrateVisitor();
                case 11 -> showMediatorLog();
                case 0 -> back = true;
                default -> System.out.println("Невірний пункт меню");
            }
        }
    }

    private void demonstrateChain() {
        CheckoutHandler chain = CheckoutChain.standard();
        List<String> names = CheckoutChain.names(chain);
        System.out.println();
        System.out.println("Ланцюжок обов'язків із " + names.size() + " ланок:");
        for (int i = 0; i < names.size(); i++) {
            System.out.println("  " + (i + 1) + ". " + names.get(i));
        }
        String name = "Іван Петренко";
        String email = "ivan.petrenko@example.com";
        String phone = "0501234567";
        Product cheap = Electronics.builder().id(9001).name("Демо-кабель").price(500).stock(50).build();
        Product expensive = Electronics.builder().id(9002).name("Демо-сервер").price(60000).stock(10).build();
        Product fragile = Book.builder().id(9003).name("Демо-книга").price(100).stock(5).author("Автор Тест").build();
        try {
            System.out.println();
            System.out.println("Пробні запуски (склад і рахунки не змінюються):");
            runScenario(chain, "1. Порожній кошик", new Cart(), name, email, phone);
            Cart badName = new Cart();
            badName.add(cheap, 1);
            runScenario(chain, "2. Некоректне ім'я покупця \"іван\"", badName, "іван", email, phone);
            Cart soldOut = new Cart();
            soldOut.add(fragile, 3);
            fragile.setStock(1);
            runScenario(chain, "3. Товар розібрали після додавання в кошик", soldOut, name, email, phone);
            Cart tooBig = new Cart();
            tooBig.add(expensive, 2);
            runScenario(chain, "4. Роздрібне замовлення на велику суму", tooBig, name, email, phone);
            Cart smallWholesale = new Cart();
            smallWholesale.setCustomerType(CustomerType.WHOLESALE);
            smallWholesale.add(cheap, 3);
            runScenario(chain, "5. Оптовий покупець замовляє лише 3 одиниці", smallWholesale, name, email, phone);
            Cart valid = new Cart();
            valid.setCustomerType(CustomerType.WHOLESALE);
            valid.add(cheap, 12);
            runScenario(chain, "6. Коректне оптове замовлення", valid, name, email, phone);
        } catch (InsufficientStockException e) {
            reportError(e);
        }
    }

    private void runScenario(CheckoutHandler chain, String title, Cart scenarioCart, String name, String email, String phone) {
        CheckoutContext context = new CheckoutContext(scenarioCart, data, name, email, phone, true);
        List<String> names = CheckoutChain.names(chain);
        System.out.println(title);
        try {
            chain.handle(context);
            System.out.println("   -> пройшло всі " + names.size() + " ланок");
        } catch (ShopException | InvalidInputException e) {
            int position = names.indexOf(context.getCurrentHandler()) + 1;
            System.out.println("   -> відхилено на ланці " + position + " \"" + context.getCurrentHandler() + "\": " + e.getMessage());
        }
    }

    private void showCommandHistory() {
        List<String> descriptions = history.undoDescriptions();
        System.out.println();
        if (descriptions.isEmpty()) {
            System.out.println("Історія дій порожня");
        } else {
            System.out.println("Виконані дії (від найновішої):");
            for (int i = 0; i < descriptions.size(); i++) {
                System.out.println("  " + (i + 1) + ". " + descriptions.get(i));
            }
        }
        System.out.println("Скасованих дій, які можна повторити: " + history.redoSize());
    }

    private void demonstrateObservers() {
        Optional<Product> first = data.getCatalog().findFirst(p -> true);
        if (first.isEmpty()) {
            System.out.println("Каталог порожній");
            return;
        }
        Product product = first.get();
        System.out.println();
        System.out.println("До кожного товару каталогу підключено спостерігачів: LowStockAlertObserver,");
        System.out.println("PriceHistoryObserver та AuditLogObserver. Змінюємо " + product.getSku() + ":");
        history.execute(new ChangePriceCommand(product, product.getPrice() + 100));
        history.execute(new ChangeStockCommand(product, 2));
        System.out.println("Скасовуємо обидві зміни (спостерігачі реагують і на скасування):");
        history.undo();
        history.undo();
        System.out.println("Історія цін (PriceHistoryObserver):");
        priceHistory.all().forEach((sku, entries) -> {
            System.out.println("  " + sku);
            entries.forEach(entry -> System.out.println("    " + entry));
        });
        System.out.println("Усі зміни також записано в журнал дій (AuditLogObserver).");
    }

    private void demonstrateThreadSafeIterator() {
        Catalog copy = data.getCatalog().copy();
        int readers = 4;
        int passes = 2000;
        int writerOperations = 3000;
        AtomicInteger safePasses = new AtomicInteger();
        AtomicInteger safeFailures = new AtomicInteger();
        AtomicInteger failFastPasses = new AtomicInteger();
        AtomicInteger failFastExceptions = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(readers * 2 + 1);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();
        try {
            futures.add(pool.submit((Callable<Void>) () -> {
                start.await();
                for (int i = 0; i < writerOperations; i++) {
                    copy.register(Book.builder().id(10000 + i).name("Тимчасова " + i).price(10 + i).stock(1)
                            .author("Автор").build());
                    if (i > 0) {
                        copy.remove(10000 + i - 1);
                    }
                    LockSupport.parkNanos(20_000);
                }
                return null;
            }));
            for (int r = 0; r < readers; r++) {
                futures.add(pool.submit((Callable<Void>) () -> {
                    start.await();
                    for (int i = 0; i < passes; i++) {
                        try {
                            for (Product p : copy.safeIterable()) {
                                p.getPrice();
                            }
                        } catch (RuntimeException e) {
                            safeFailures.incrementAndGet();
                        }
                        safePasses.incrementAndGet();
                    }
                    return null;
                }));
                futures.add(pool.submit((Callable<Void>) () -> {
                    start.await();
                    for (int i = 0; i < passes; i++) {
                        try {
                            for (Product p : copy) {
                                p.getPrice();
                                Thread.yield();
                            }
                        } catch (ConcurrentModificationException e) {
                            failFastExceptions.incrementAndGet();
                        }
                        failFastPasses.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<Void> future : futures) {
                future.get();
            }
            System.out.println();
            System.out.println("Один потік змінює каталог (" + writerOperations + " додавань і видалень), " + readers
                    + " + " + readers + " потоків одночасно його обходять:");
            System.out.println("  Потокобезпечний ітератор-знімок: обходів " + safePasses.get()
                    + ", винятків " + safeFailures.get());
            System.out.println("  Звичайний fail-fast ітератор:    обходів " + failFastPasses.get()
                    + ", ConcurrentModificationException " + failFastExceptions.get());
            System.out.println("Знімок робиться під блокуванням читання, тому ітератор бачить узгоджений стан каталогу.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AppLogger.error("Перервано демонстрацію ітератора", e);
        } catch (ExecutionException e) {
            reportError(e);
        } finally {
            pool.shutdown();
        }
    }

    private void demonstrateStates() {
        System.out.println();
        System.out.println("Стан наявності товару (AvailabilityState):");
        Product demo = Electronics.builder().id(9100).name("Демо-стан").price(1000).stock(20).build();
        for (int stock : new int[]{20, 4, 0}) {
            demo.setStock(stock);
            AvailabilityState state = demo.getAvailability();
            System.out.println(String.format("  залишок %2d -> %-16s (%s), замовлення: %s, максимум: %d, порада: %s",
                    stock, state.getClass().getSimpleName(), state.status().getLabel(),
                    state.canOrder() ? "можна" : "не можна", state.maxQuantity(stock), state.advice()));
        }
        demo.setStock(4);
        try {
            new Cart().add(demo, 5);
        } catch (InsufficientStockException e) {
            System.out.println("  Спроба замовити 5 шт. при залишку 4: " + e.getMessage());
        }
        System.out.println();
        System.out.println("Життєвий цикл замовлення (OrderState):");
        Invoice invoice = Invoice.builder().number(999998).customerName("Демо Користувач")
                .addLine(1, "Демо", 1, 100.0, 0.0, 0.0).build();
        try {
            printOrderState(invoice);
            invoice.pay();
            printOrderState(invoice);
            invoice.ship();
            printOrderState(invoice);
            invoice.deliver();
            printOrderState(invoice);
            invoice.cancel();
        } catch (InvalidStatusTransitionException e) {
            System.out.println("  Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        Invoice cancelled = Invoice.builder().number(999997).customerName("Демо Користувач")
                .addLine(1, "Демо", 1, 100.0, 0.0, 0.0).build();
        try {
            cancelled.cancel();
            printOrderState(cancelled);
            cancelled.pay();
        } catch (InvalidStatusTransitionException e) {
            System.out.println("  Перехоплено " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void printOrderState(Invoice invoice) {
        OrderState state = invoice.getStatus().state();
        System.out.println("  " + state.getClass().getSimpleName() + ": " + state.description()
                + ", можливі переходи: " + invoice.getStatus().nextStatuses());
    }

    private void demonstrateStrategies() {
        double amount = 10000;
        System.out.println();
        System.out.println(String.format("Способи оплати (PaymentStrategy) для суми %.2f:", amount));
        for (PaymentStrategy strategy : PaymentStrategies.all()) {
            System.out.println(String.format("  %-20s комісія %8.2f, разом %10.2f (%s)",
                    strategy.name(), strategy.fee(amount), strategy.totalToPay(amount), strategy.instructions()));
        }
        System.out.println();
        System.out.println("Формати експорту (ExportStrategy):");
        exportReport();
    }

    private void demonstrateTemplates() {
        System.out.println();
        System.out.println(new InventoryReportTemplate().generate(data));
        System.out.println(new SalesReportTemplate().generate(data));
        System.out.println(new CustomerReportTemplate().generate(data));
    }

    private void demonstrateVisitor() {
        List<Product> products = data.getCatalog().getAll();
        if (products.isEmpty()) {
            System.out.println("Каталог порожній");
            return;
        }
        DetailsVisitor details = new DetailsVisitor();
        JsonVisitor json = new JsonVisitor();
        StatsVisitor stats = new StatsVisitor();
        System.out.println();
        System.out.println("DetailsVisitor (замість instanceof у звіті інвентаризації):");
        for (Product p : products) {
            System.out.println(String.format("  %-9s %s", p.getSku(), p.accept(details)));
        }
        System.out.println();
        System.out.println("JsonVisitor (нова операція, використовується в експорті JSON):");
        for (Product p : products.subList(0, Math.min(3, products.size()))) {
            System.out.println("  " + p.accept(json));
        }
        System.out.println();
        System.out.println("StatsVisitor (замість instanceof у розбитті на списки та статистиці):");
        for (Product p : products) {
            p.accept(stats);
        }
        stats.summary().forEach(line -> System.out.println("  " + line));
    }

    private void showMediatorLog() {
        List<String> events = mediator.eventLog();
        System.out.println();
        if (events.isEmpty()) {
            System.out.println("Подій ще не було: додайте або видаліть товар, оформіть чи змініть замовлення");
            return;
        }
        System.out.println("Події, оброблені посередником (відправник -> тип: повідомлення):");
        int from = Math.max(0, events.size() - 15);
        for (int i = from; i < events.size(); i++) {
            System.out.println("  " + (i + 1) + ". " + events.get(i));
        }
    }

    private void writeInvoiceFile(Invoice invoice) {
        try {
            DataStorage.writeInvoice(invoice, AppPaths.INVOICE_DIR);
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private void save() {
        try {
            FileManager.ensureDirectory(AppPaths.DATA_DIR);
            DataStorage.save(data, AppPaths.SER_FILE);
        } catch (StorageException e) {
            reportError(e);
        }
    }

    private String readLine(String prompt) {
        System.out.print(prompt);
        return scanner.hasNextLine() ? scanner.nextLine() : "";
    }

    private int readInt(String prompt) {
        while (true) {
            System.out.print(prompt);
            if (!scanner.hasNextLine()) {
                return 0;
            }
            try {
                return Parsers.parseInt("число", scanner.nextLine());
            } catch (InvalidInputException e) {
                System.out.println("Введіть ціле число");
            }
        }
    }

    private double readDouble(String prompt) {
        while (true) {
            System.out.print(prompt);
            if (!scanner.hasNextLine()) {
                return 0;
            }
            try {
                return Parsers.parseDouble("число", scanner.nextLine());
            } catch (InvalidInputException e) {
                System.out.println("Введіть число");
            }
        }
    }
}
