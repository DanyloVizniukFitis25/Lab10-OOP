package shop;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public abstract class ReportTemplate {
    public final String generate(ShopData data) {
        StringBuilder sb = new StringBuilder();
        sb.append(header()).append('\n');
        sb.append(body(data));
        if (showFooter()) {
            sb.append(footer(data));
        }
        return sb.toString();
    }

    protected abstract String title();

    protected abstract String body(ShopData data);

    protected String header() {
        return "========== " + title() + " ==========";
    }

    protected boolean showFooter() {
        return true;
    }

    protected String footer(ShopData data) {
        return "Сформовано: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) + "\n";
    }
}
