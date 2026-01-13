package com.backupagent.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.backupagent.repository.ProcedureRepository;
import com.backupagent.repository.RunRepository;
import com.backupagent.scheduler.ProcedureScheduler;

@Controller
public class DashboardController {

    private final ProcedureRepository procedureRepository;
    private final RunRepository runRepository;
    private final ProcedureScheduler procedureScheduler;

    public DashboardController(ProcedureRepository procedureRepository, RunRepository runRepository, ProcedureScheduler procedureScheduler) {
        this.procedureRepository = procedureRepository;
        this.runRepository = runRepository;
        this.procedureScheduler = procedureScheduler;
    }

    @GetMapping({"/", "/dashboard"})
    public String dashboard(Model model) {
        var procedures = procedureRepository.findAll();
        var rows = procedures.stream().map(p -> {
            com.backupagent.web.controller.ProcedureController.ProcedureRow r = new com.backupagent.web.controller.ProcedureController.ProcedureRow();
            r.procedure = p;
            r.lastRun = runRepository.findTopByProcedureIdOrderByStartedAtDesc(p.getId()).orElse(null);
            r.nextRun = procedureScheduler.computeNextRun(p).map(java.time.ZonedDateTime::toString).orElse("");
            return r;
        }).toList();
        model.addAttribute("procedureRows", rows);
        model.addAttribute("runs", runRepository.findAll());
        return "dashboard";
    }
}
