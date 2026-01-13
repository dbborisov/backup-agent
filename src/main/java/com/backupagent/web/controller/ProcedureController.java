package com.backupagent.web.controller;

import com.backupagent.domain.PipelineStepEntity;
import com.backupagent.domain.ProcedureEntity;
import com.backupagent.domain.step.StepType;
import com.backupagent.domain.RunEntity;
import com.backupagent.domain.RunTrigger;
import com.backupagent.engine.ProcedureExecutionService;
import com.backupagent.scheduler.ProcedureScheduler;
import com.backupagent.scheduler.CronUtils;
import com.backupagent.repository.PipelineStepRepository;
import com.backupagent.repository.ProcedureRepository;
import com.backupagent.repository.RunRepository;
import com.backupagent.repository.SftpProfileRepository;
import com.backupagent.repository.OracleProfileRepository;
import com.backupagent.service.PipelineValidator;
import com.backupagent.web.dto.ProcedureForm;
import com.backupagent.web.dto.StepPayload;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/procedures")
public class ProcedureController {

    private final ProcedureRepository procedureRepository;
    private final PipelineStepRepository pipelineStepRepository;
    private final PipelineValidator pipelineValidator;
    private final ProcedureExecutionService procedureExecutionService;
    private final ProcedureScheduler procedureScheduler;
    private final RunRepository runRepository;
    private final SftpProfileRepository sftpProfileRepository;
    private final OracleProfileRepository oracleProfileRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ProcedureController(ProcedureRepository procedureRepository,
                               PipelineStepRepository pipelineStepRepository,
                               PipelineValidator pipelineValidator,
                               ProcedureExecutionService procedureExecutionService,
                               ProcedureScheduler procedureScheduler,
                               RunRepository runRepository,
                               SftpProfileRepository sftpProfileRepository,
                               OracleProfileRepository oracleProfileRepository) {
        this.procedureRepository = procedureRepository;
        this.pipelineStepRepository = pipelineStepRepository;
        this.pipelineValidator = pipelineValidator;
        this.procedureExecutionService = procedureExecutionService;
        this.procedureScheduler = procedureScheduler;
        this.runRepository = runRepository;
        this.sftpProfileRepository = sftpProfileRepository;
        this.oracleProfileRepository = oracleProfileRepository;
    }

    @GetMapping
    public String list(Model model) {
        var procedures = procedureRepository.findAll();
        var rows = procedures.stream().map(p -> {
            ProcedureRow r = new ProcedureRow();
            r.procedure = p;
            r.lastRun = runRepository.findTopByProcedureIdOrderByStartedAtDesc(p.getId()).orElse(null);
            r.nextRun = procedureScheduler.computeNextRun(p).map(java.time.ZonedDateTime::toString).orElse("");
            return r;
        }).collect(java.util.stream.Collectors.toList());
        model.addAttribute("procedureRows", rows);
        return "procedures";
    }

    @GetMapping("/new")
    public String create(Model model) {
        if (!model.containsAttribute("procedureForm")) {
            model.addAttribute("procedureForm", new ProcedureForm());
        }
        model.addAttribute("stepTypes", StepType.values());
        model.addAttribute("sftpProfiles", sftpProfileRepository.findAll());
        model.addAttribute("oracleProfiles", oracleProfileRepository.findAll());
        model.addAttribute("mode", "create");
        return "procedure-wizard";
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable Long id, Model model) {
        model.addAttribute("mode", "edit");
        procedureRepository.findById(id).ifPresent(p -> {
            model.addAttribute("procedure", p);
            if (!model.containsAttribute("procedureForm")) {
                model.addAttribute("procedureForm", toForm(p));
            }
        });
        model.addAttribute("stepTypes", StepType.values());
        model.addAttribute("sftpProfiles", sftpProfileRepository.findAll());
        model.addAttribute("oracleProfiles", oracleProfileRepository.findAll());
        return "procedure-wizard";
    }

    @PostMapping
    public String save(@ModelAttribute ProcedureForm form,
                       @RequestParam(name = "enabled", required = false) String enabled,
                       RedirectAttributes redirectAttributes) {
        ProcedureEntity p = new ProcedureEntity();
        form.setEnabled(enabled != null);
        applyForm(form, p);
        // Validate cron early so it doesn't silently do nothing
        try {
            CronUtils.normalizeAndValidate(p.getCronExpression());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "Invalid cron: " + e.getMessage());
            redirectAttributes.addFlashAttribute("procedureForm", form);
            return "redirect:/procedures/new";
        }
        List<PipelineValidator.StepSpec> steps = parseSteps(form, p, false);
        List<String> validation = pipelineValidator.validate(steps);
        if (!validation.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", String.join("; ", validation));
            redirectAttributes.addFlashAttribute("procedureForm", form);
            return "redirect:/procedures/new";
        }
        ProcedureEntity saved = procedureRepository.save(p);
        pipelineStepRepository.saveAll(saved.getSteps());
        procedureScheduler.reschedule(saved.getId());
        redirectAttributes.addFlashAttribute("message", "Procedure created");
        return "redirect:/procedures";
    }

    @PostMapping("/{id}")
    public String update(@PathVariable Long id,
                         @ModelAttribute ProcedureForm form,
                         @RequestParam(name = "enabled", required = false) String enabled,
                         RedirectAttributes redirectAttributes) {
        ProcedureEntity p = procedureRepository.findById(id).orElse(null);
        if (p == null) {
            redirectAttributes.addFlashAttribute("error", "Procedure not found");
            return "redirect:/procedures";
        }
        form.setEnabled(enabled != null);
        applyForm(form, p);
        // Validate cron early so it doesn't silently do nothing
        try {
            CronUtils.normalizeAndValidate(p.getCronExpression());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "Invalid cron: " + e.getMessage());
            redirectAttributes.addFlashAttribute("procedureForm", form);
            return "redirect:/procedures/" + id;
        }
        List<PipelineValidator.StepSpec> steps = parseSteps(form, p, true);
        List<String> validation = pipelineValidator.validate(steps);
        if (!validation.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", String.join("; ", validation));
            redirectAttributes.addFlashAttribute("procedureForm", form);
            return "redirect:/procedures/" + id;
        }
        procedureRepository.save(p);
        procedureScheduler.reschedule(p.getId());
        redirectAttributes.addFlashAttribute("message", "Procedure updated");
        return "redirect:/procedures";
    }

    public static class ProcedureRow {
        public ProcedureEntity procedure;
        public RunEntity lastRun;
        public String nextRun;
    }

    @PostMapping("/{id}/run")
    public String runNow(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            RunEntity run = procedureExecutionService.runNow(id, RunTrigger.MANUAL);
            redirectAttributes.addFlashAttribute("message", "Run started: #" + run.getId() + " (" + run.getStatus() + ")");
            return "redirect:/dashboard";
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "Failed to run procedure: " + e.getMessage());
            return "redirect:/procedures";
        }
    }

    private void applyForm(ProcedureForm form, ProcedureEntity p) {
        p.setName(form.getName());
        p.setPrefix(form.getPrefix());
        p.setExt(form.getExt());
        p.setCronExpression(form.getCronExpression());
        p.setTimeZone(form.getTimeZone())private List<PipelineValidator.StepSpec> parseSteps(ProcedureForm form, ProcedureEntity procedure, boolean isUpdate) {
    List<PipelineValidator.StepSpec> specs = new ArrayList<>();
    if (form.getStepsPayload() == null || form.getStepsPayload().isBlank()) {
        if (!isUpdate) {
            procedure.getSteps().clear();
        }
        return specs;
    }

    try {
        List<StepPayload> payloads = objectMapper.readValue(form.getStepsPayload(), new TypeReference<>() {});
        payloads = payloads.stream()
                .filter(p -> p.getType() != null)
                .sorted(Comparator.comparingInt(StepPayload::getOrd))
                .collect(Collectors.toList());

        List<ParsedStep> desired = new ArrayList<>();
        for (StepPayload sp : payloads) {
            String paramsJson = sp.getParams() != null ? objectMapper.writeValueAsString(sp.getParams()) : null;
            desired.add(new ParsedStep(sp.getId(), sp.getType(), paramsJson));
            specs.add(new PipelineValidator.StepSpec(sp.getType(), paramsJson));
        }

        if (isUpdate) {
            syncStepsUpdate(procedure, desired);
        } else {
            // create: rebuild steps sequentially (ord is 1..N in DB)
            procedure.getSteps().clear();
            int ord = 1;
            for (ParsedStep ds : desired) {
                procedure.addStep(ord++, ds.type, ds.paramsJson);
            }
        }
    } catch (Exception e) {
        specs.clear();
    }

    return specs;
}

private void syncStepsUpdate(ProcedureEntity procedure, List<ParsedStep> desired) {
    if (procedure.getId() == null) return;

    // Load existing steps in a stable order
    List<PipelineStepEntity> existing = pipelineStepRepository.findByProcedureIdOrderByOrd(procedure.getId());

    // Phase A: move all existing steps to temporary negative ord values to avoid unique collisions
    int tmp = -1000;
    for (PipelineStepEntity s : existing) {
        s.setOrd(tmp--);
    }
    pipelineStepRepository.flush();

    Map<Long, PipelineStepEntity> byId = new HashMap<>();
    for (PipelineStepEntity s : existing) {
        byId.put(s.getId(), s);
    }

    Set<Long> keepIds = new HashSet<>();
    int ord = 1;

    for (ParsedStep ds : desired) {
        PipelineStepEntity step = null;

        if (ds.id != null) {
            step = byId.get(ds.id);
        }

        if (step == null) {
            step = new PipelineStepEntity();
            step.setProcedure(procedure);
            procedure.getSteps().add(step);
        }

        step.setOrd(ord++);
        step.setStepType(ds.type);
        step.setParamsJson(ds.paramsJson);

        if (step.getId() != null) {
            keepIds.add(step.getId());
        }
    }

    // Remove steps that are no longer present
    for (PipelineStepEntity s : existing) {
        if (!keepIds.contains(s.getId())) {
            procedure.getSteps().remove(s); // orphanRemoval deletes it
        }
    }

    pipelineStepRepository.flush();
}

private static class ParsedStep {
    final Long id;
    final StepType type;
    final String paramsJson;

    ParsedStep(Long id, StepType type, String paramsJson) {
        this.id = id;
        this.type = type;
        this.paramsJson = paramsJson;
    }
}        } catch (Exception e) {
            specs.clear();
        }
        return specs;
    }

    private ProcedureForm toForm(ProcedureEntity p) {
        ProcedureForm form = new ProcedureForm();
        form.setName(p.getName());
        form.setPrefix(p.getPrefix());
        form.setExt(p.getExt());
        form.setCronExpression(p.getCronExpression());
        form.setTimeZone(p.getTimeZone());
        form.setSeqWidth(p.getSeqWidth());
        form.setEnabled(p.isEnabled());
        String steps = p.getSteps().stream()
                .sorted(Comparator.comparingInt(PipelineStepEntity::getOrd))
                .map(s -> {
                    StepPayload payload = new StepPayload();
                    payload.setId(s.getId());
                    payload.setOrd(s.getOrd());
                    payload.setType(s.getStepType());
                    try {
                        if (s.getParamsJson() != null) {
                            payload.setParams(objectMapper.readValue(s.getParamsJson(), new TypeReference<>() {}));
                        }
                    } catch (Exception ignored) {
                    }
                    return payload;
                })
                .collect(Collectors.collectingAndThen(Collectors.toList(), list -> {
                    try {
                        return objectMapper.writeValueAsString(list);
                    } catch (Exception e) {
                        return "[]";
                    }
                }));
        form.setStepsPayload(steps);
        return form;
    }
}
