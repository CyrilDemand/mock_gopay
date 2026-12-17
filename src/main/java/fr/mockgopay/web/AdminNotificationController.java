package fr.mockgopay.web;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.mockgopay.domain.DeliveryStatus;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.repo.NotificationDeliveryRepository;
import fr.mockgopay.service.EchoStore;
import fr.mockgopay.service.NotificationService;

@Controller
@RequestMapping("/admin/notifications")
public class AdminNotificationController {

    private final NotificationDeliveryRepository deliveries;
    private final NotificationService notifications;
    private final EchoStore echo;

    public AdminNotificationController(NotificationDeliveryRepository deliveries, NotificationService notifications, EchoStore echo) {
        this.deliveries = deliveries;
        this.notifications = notifications;
        this.echo = echo;
    }

    @GetMapping
    public String list(@RequestParam(required = false) DeliveryStatus status, @RequestParam(required = false) Long paymentId, Model model) {
        model.addAttribute("deliveries", deliveries.search(status, paymentId, PageRequest.of(0, 300)));
        model.addAttribute("statuses", DeliveryStatus.values());
        model.addAttribute("status", status);
        model.addAttribute("paymentId", paymentId);
        model.addAttribute("received", echo.list().stream().limit(50).toList());
        return "admin/notifications";
    }

    @PostMapping("/{id}/retry")
    public String retry(@PathVariable long id, @RequestParam(required = false) String back, RedirectAttributes ra) {
        notifications.retryNow(id, EventSource.ADMIN);
        ra.addFlashAttribute("flashSuccess", "Notification " + id + " relancée.");
        return "redirect:" + (back != null && back.startsWith("/admin/") ? back : "/admin/notifications");
    }

    @PostMapping("/echo/clear")
    public String clearEcho(RedirectAttributes ra) {
        echo.clear();
        ra.addFlashAttribute("flashSuccess", "Récepteur de test vidé.");
        return "redirect:/admin/notifications";
    }
}
