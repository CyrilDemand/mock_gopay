package fr.mockworldline.service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.stereotype.Component;


/** Aides de formatage pour les gabarits Thymeleaf : ${@fmt.money(...)}. */
@Component("fmt")
public class Formats {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

    public String money(Long cents, String currency) {
        if (cents == null) {
            return "";
        }
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.FRANCE);
        nf.setMinimumFractionDigits(2);
        nf.setMaximumFractionDigits(2);
        return nf.format(BigDecimal.valueOf(cents, 2)) + " " + (currency == null ? "" : currency);
    }

    public String dateTime(Instant i) {
        return i == null ? "" : DATE_TIME.format(i);
    }

    public String time(Instant i) {
        return i == null ? "" : TIME.format(i);
    }

    public String product(Integer id) {
        return TestCards.productLabel(id);
    }

    /** Masque un secret pour l'affichage (les 4 premiers caractères restent visibles). */
    public String secret(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return s.length() <= 4 ? "••••" : s.substring(0, 4) + "••••••";
    }
}
