package com.aaa.myshop.user;

import com.aaa.myshop.common.BusinessException;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class UserController {
    private final UserService service;
    private final AppUserRepository users;

    UserController(UserService service, AppUserRepository users) {
        this.service = service;
        this.users = users;
    }

    @GetMapping("/users")
    String list(Model model) {
        model.addAttribute("users", users.findAllByOrderByActiveDescUsernameAsc());
        model.addAttribute("roles", Role.values());
        return "users";
    }

    @PostMapping("/users")
    String add(@RequestParam String username, @RequestParam String fullName, @RequestParam String password,
               @RequestParam Role role, RedirectAttributes flash) {
        try {
            flash.addFlashAttribute("message", service.add(username, fullName, password, role).getUsername() + " can now log in.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("username", username);
            flash.addFlashAttribute("fullName", fullName);
            flash.addFlashAttribute("role", role);
        }
        return "redirect:/users";
    }

    @GetMapping("/users/{id}")
    String edit(@PathVariable Long id, Model model) {
        model.addAttribute("account", service.get(id));
        model.addAttribute("roles", Role.values());
        return "user";
    }

    @PostMapping("/users/{id}")
    String change(@PathVariable Long id, @RequestParam String fullName, @RequestParam Role role,
                  @RequestParam(defaultValue = "false") boolean active, Principal me, RedirectAttributes flash) {
        try {
            service.change(id, fullName, role, active, me.getName());
            flash.addFlashAttribute("message", "User saved.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users/" + id;
    }

    @PostMapping("/users/{id}/password")
    String reset(@PathVariable Long id, @RequestParam String password, RedirectAttributes flash) {
        try {
            service.resetPassword(id, password);
            flash.addFlashAttribute("message", "Password changed. The user must log in again.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users/" + id;
    }

    @GetMapping("/account")
    String account() {
        return "account";
    }

    @PostMapping("/account")
    String changePassword(@RequestParam String current, @RequestParam String password, Principal me,
                          HttpSession session, RedirectAttributes flash) {
        try {
            service.changeOwnPassword(me.getName(), current, password, session.getId());
            flash.addFlashAttribute("message", "Password changed.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/account";
    }
}
