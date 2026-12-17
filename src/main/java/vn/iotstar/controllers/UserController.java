package vn.iotstar.controllers;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.iotstar.entity.User;
import vn.iotstar.services.UserService;

/** Buoc 8 (bai giang): API can header "Authorization: Bearer &lt;token&gt;". */
@RequestMapping("/users")
@RestController
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /**
     * Sua loi slide: lay User tu @AuthenticationPrincipal thay vi ep kieu getPrincipal()
     * (tranh ClassCastException khi principal la chuoi "anonymousUser").
     */
    @GetMapping("/me")
    public ResponseEntity<User> authenticatedUser(@AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(currentUser);
    }

    /** Sua loi slide: map ca "" va "/" de GET /users va GET /users/ deu chay (Boot 3 bo trailing-slash match). */
    @GetMapping({"", "/"})
    public ResponseEntity<List<User>> allUsers() {
        List<User> users = userService.allUsers();

        return ResponseEntity.ok(users);
    }
}
