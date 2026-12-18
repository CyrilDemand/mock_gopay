package fr.mockworldline.api;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;

/** Toute autre route /v2 : 404 au format Worldline (le SDK lève ReferenceException, pas NotFoundException). */
@RestController
@Hidden
public class CatchAllApiController {

    @RequestMapping({"/v2", "/v2/**"})
    public void notSimulated(HttpServletRequest request) {
        throw Errors.notSimulated(request.getMethod(), request.getRequestURI());
    }
}
