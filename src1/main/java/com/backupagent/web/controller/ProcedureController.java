package com.backupagent.web.controller;

import com.backupagent.domain.PipelineStepEntity;
import com.backupagent.domain.ProcedureEntity;
import com.backupagent.domain.step.StepType;
import com.backupagent.repository.PipelineStepRepository;
import com.backupagent.repository.ProcedureRepository;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/procedures")
public class ProcedureController {

    private final ProcedureRepository procedureRepository;
    private final PipelineStepRepository pipelineStepRepository;
    private final PipelineValidator pipelineValidator;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ProcedureController(ProcedureRepository procedureRepository, PipelineStepRepository pipelineStepRepository, PipelineValidator pipelineValidator) {
        this.procedureRepository = procedureRepository;
        this.pipelineStepRepository = pipelineStepRepository;
        this.pipelineValidator = pipelineValidator;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("procedures", procedureRepository.findAll());
        return "procedures";
    }

    @GetMapping("/new")
    public String create(Model model) {
        if (!model.containsAttribute("procedureForm")) {
            model.addAttribute("procedureForm", new ProcedureForm());
        }
        model.addAttribute("stepTypes", StepType.values());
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
        return "procedure-wizard";
    }

    @PostMapping
    public String save(@ModelAttribute ProcedureForm form, RedirectAttributes redirectAttributes) {
        ProcedureEntity p = new ProcedureEntity();
        applyForm(form, p);
        List<PipelineValidator.StepSpec> steps = parseSteps(form, p, false);
        List<String> validation = pipelineValidator.validate(steps);
        if (!validation.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", String.join("; ", validation));
            redirectAttributes.addFlashAttribute("procedureForm", form);
            return "redirect:/procedures/new";
        }
        ProcedureEntity saved = procedureRepository.save(p);
        pipelineStepRepository.saveAll(saved.getSteps());
        redirectAttributes.addFlashAttribute("message", "Procedure created");
        return "redirect:/procedures";
    }

    @PostMapping("/{id}")
    public String update(@PathVariable Long id, @ModelAttribute ProcedureForm form, RedirectAttributes redirectAttributes) {
        ProcedureEntity p = procedureRepository.findById(id).orElse(null);
        if (p == null) {
            redirectAttributes.addFlashAttribute("error", "Procedure not found");
            return "redirect:/procedures";
        }
        p.getSteps().clear();
        applyForm(form, p);
        List<PipelineValidator.StepSpec> steps = parseSteps(form, p, true);
        List<String> validation = pipelineValidator.validate(steps);
        if (!validation.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", String.join("; ", validation));
            redirectAttributes.addFlashAttribute("procedureForm", form);
            return "redirect:/procedures/" + id;
        }
        procedureRepository.save(p);
        redirectAttributes.addFlashAttribute("message", "Procedure updated");
        return "redirect:/procedures";
    }

    private void applyForm(ProcedureForm form, ProcedureEntity p) {
        p.setName(form.getName());
        p.setPrefix(form.getPrefix());
        p.setExt(form.getExt());
        p.setCronExpression(form.getCronExpression());
        p.setTimeZone(form.getTimeZone());
        p.setSeqWidth(form.getSeqWidth());
        p.setEnabled(form.isEnabled());
    }

    private List<PipelineValidator.StepSpec> parseSteps(ProcedureForm form, ProcedureEntity procedure, boolean isUpdate) {
        List<PipelineValidator.StepSpec> specs = new ArrayList<>();
        if (form.getStepsPayload() == null || form.getStepsPayload().isBlank()) {
            return specs;
        }
        try {
            List<StepPayload> steps = objectMapper.readValue(form.getStepsPayload(), new TypeReference<>() {});
            steps.sort(Comparator.comparingInt(StepPayload::getOrd));
            for (StepPayload sp : steps) {
                if (sp.getType() == null) continue;
                String paramsJson = sp.getParams() != null ? objectMapper.writeValueAsString(sp.getParams()) : null;
                procedure.addStep(sp.getOrd(), sp.getType(), paramsJson);
                specs.add(new PipelineValidator.StepSpec(sp.getType(), paramsJson));
            }
        } catch (Exception e) {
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
