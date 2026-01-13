package com.backupagent.web.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.backupagent.service.SetupService;
import com.backupagent.web.dto.SetupRequest;

@Controller
public class SetupController {

    private final SetupService setupService;

    public SetupController(SetupService setupService) {
        this.setupService = setupService;
    }

    @GetMapping("/setup")
    public String setup(Model model) {
        if (setupService.isInitialSetupComplete()) {
            return "redirect:/dashboard";
        }
        if (!model.containsAttribute("setupRequest")) {
            model.addAttribute("setupRequest", new SetupRequest());
        }
        return "setup";
    }

    @PostMapping("/setup")
    public String submit(@Valid @ModelAttribute("setupRequest") SetupRequest setupRequest,
                         BindingResult bindingResult,
                         RedirectAttributes redirectAttributes,
                         Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("setupRequest", setupRequest);
            return "setup";
        }
        setupService.saveInitialSetup(setupRequest);
        redirectAttributes.addFlashAttribute("message", "Initial setup saved. You can now log in.");
        return "redirect:/login";
    }
}
