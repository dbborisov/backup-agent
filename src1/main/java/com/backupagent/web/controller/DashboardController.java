package com.backupagent.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.backupagent.repository.ProcedureRepository;
import com.backupagent.repository.RunRepository;

@Controller
public class DashboardController {

    private final ProcedureRepository procedureRepository;
    private final RunRepository runRepository;

    public DashboardController(ProcedureRepository procedureRepository, RunRepository runRepository) {
        this.procedureRepository = procedureRepository;
        this.runRepository = runRepository;
    }

    @GetMapping({"/", "/dashboard"})
    public String dashboard(Model model) {
        model.addAttribute("procedures", procedureRepository.findAll());
        model.addAttribute("runs", runRepository.findAll());
        return "dashboard";
    }
}
