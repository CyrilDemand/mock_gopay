package fr.mockgopay.service;

import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Component;

import fr.mockgopay.api.dto.GopayModels.AdditionalParam;
import fr.mockgopay.api.dto.GopayModels.BankAccount;
import fr.mockgopay.api.dto.GopayModels.Contact;
import fr.mockgopay.api.dto.GopayModels.Item;
import fr.mockgopay.api.dto.GopayModels.Payer;
import fr.mockgopay.api.dto.GopayModels.PaymentCard;
import fr.mockgopay.api.dto.GopayModels.PaymentResponse;
import fr.mockgopay.api.dto.GopayModels.Preauthorization;
import fr.mockgopay.api.dto.GopayModels.Recurrence;
import fr.mockgopay.api.dto.GopayModels.Target;
import fr.mockgopay.domain.Payment;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Conversion entité -> JSON GoPay. */
@Component
public class PaymentMapper {

    private final ObjectMapper json;

    public PaymentMapper(ObjectMapper json) {
        this.json = json;
    }

    public PaymentResponse toResponse(Payment p, String baseUrl) {
        PaymentCard card = p.getCardNumber() == null ? null : new PaymentCard(p.getCardNumber(), p.getCardExpiration(),
                p.getCardBrand(), p.getCardIssuerCountry(), p.getCardIssuerBank());
        BankAccount bank = p.getBankSwift() == null ? null : new BankAccount(null, p.getBankSwift(), null);
        Contact contact = new Contact(p.getContactFirstName(), p.getContactLastName(), p.getContactEmail(),
                p.getContactPhone(), p.getContactCity(), p.getContactStreet(), p.getContactPostalCode(),
                p.getContactCountryCode());
        Payer payer = new Payer(split(p.getAllowedInstruments()), p.getDefaultInstrument(), split(p.getAllowedSwifts()),
                p.getDefaultSwift(), contact, card, bank);
        Recurrence recurrence = p.getRecurrenceCycle() == null ? null : new Recurrence(p.getRecurrenceCycle(),
                p.getRecurrencePeriod(), p.getRecurrenceDateTo(), p.getRecurrenceState());
        Preauthorization preauth = p.isPreauthorization() ? new Preauthorization(true, p.getPreauthorizationState()) : null;
        String gwUrl = baseUrl == null ? null : baseUrl + "/gw/v3/" + p.getGwToken();
        return new PaymentResponse(p.getId(), p.getParentId(), p.getOrderNumber(), p.getState().name(), p.getSubState(),
                p.getAmount(), p.getCurrency(), p.getPaymentInstrument(), payer, new Target(p.getTargetType(), p.getGoid()),
                recurrence, preauth, additionalParams(p), p.getLang(), gwUrl);
    }

    public List<AdditionalParam> additionalParams(Payment p) {
        if (p.getAdditionalParamsJson() == null) {
            return null;
        }
        return json.readValue(p.getAdditionalParamsJson(), new TypeReference<List<AdditionalParam>>() { });
    }

    public List<Item> items(Payment p) {
        if (p.getItemsJson() == null) {
            return List.of();
        }
        return json.readValue(p.getItemsJson(), new TypeReference<List<Item>>() { });
    }

    public String toJson(Object o) {
        return o == null ? null : json.writeValueAsString(o);
    }

    public String toPrettyJson(Object o) {
        return json.writerWithDefaultPrettyPrinter().writeValueAsString(o);
    }

    private static List<String> split(String s) {
        return s == null || s.isBlank() ? null : Arrays.asList(s.split(","));
    }
}
