package vn.iotstar.controllers;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Buoc 10 - Render in Ajax (AuthController trong slide 34): chi tra ve view,
 * du lieu duoc nap bang AJAX trong static/js/mainjs.js.
 */
@Controller
public class ViewController {

    @GetMapping({"/", "/login"})
    public String index() {
        return "login";
    }

    @GetMapping("/user/profile")
    public String profile() {
        return "profile";
    }
}
