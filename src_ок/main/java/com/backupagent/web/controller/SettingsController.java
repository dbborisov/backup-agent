package com.backupagent.web.controller;

import com.backupagent.domain.DocTypeMappingEntity;
import com.backupagent.domain.OracleProfileEntity;
import com.backupagent.domain.SftpProfileEntity;
import com.backupagent.repository.DocTypeMappingRepository;
import com.backupagent.repository.OracleProfileRepository;
import com.backupagent.repository.SftpProfileRepository;
import com.backupagent.service.AllowedRootsService;
import com.backupagent.web.dto.DocTypeRequest;
import com.backupagent.web.dto.OracleProfileRequest;
import com.backupagent.web.dto.SftpProfileRequest;
import com.backupagent.web.dto.FsRootsRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@PreAuthorize("hasRole('ADMIN')")
public class SettingsController {

    private final SftpProfileRepository sftpProfileRepository;
    private final OracleProfileRepository oracleProfileRepository;
    private final DocTypeMappingRepository docTypeMappingRepository;
    private final AllowedRootsService allowedRootsService;

    public SettingsController(SftpProfileRepository sftpProfileRepository,
                              OracleProfileRepository oracleProfileRepository,
                              DocTypeMappingRepository docTypeMappingRepository,
                              AllowedRootsService allowedRootsService) {
        this.sftpProfileRepository = sftpProfileRepository;
        this.oracleProfileRepository = oracleProfileRepository;
        this.docTypeMappingRepository = docTypeMappingRepository;
        this.allowedRootsService = allowedRootsService;
    }

    @GetMapping("/settings")
    public String settings(Model model) {
        model.addAttribute("sftpProfiles", sftpProfileRepository.findAll());
        model.addAttribute("oracleProfiles", oracleProfileRepository.findAll());
        model.addAttribute("docTypes", docTypeMappingRepository.findAll());
        if (!model.containsAttribute("fsRootsForm")) {
            FsRootsRequest req = new FsRootsRequest();
            req.setRootsText(allowedRootsService.getAllowedRootsText());
            model.addAttribute("fsRootsForm", req);
        }
        if (!model.containsAttribute("sftpForm")) {
            model.addAttribute("sftpForm", new SftpProfileRequest());
        }
        if (!model.containsAttribute("oracleForm")) {
            model.addAttribute("oracleForm", new OracleProfileRequest());
        }
        if (!model.containsAttribute("docTypeForm")) {
            model.addAttribute("docTypeForm", new DocTypeRequest());
        }
        return "settings";
    }

    @PostMapping("/settings/sftp")
    public String addSftp(@Valid @ModelAttribute("sftpForm") SftpProfileRequest form,
                          BindingResult bindingResult,
                          RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("org.springframework.validation.BindingResult.sftpForm", bindingResult);
            redirectAttributes.addFlashAttribute("sftpForm", form);
            return "redirect:/settings";
        }
        SftpProfileEntity e = new SftpProfileEntity();
        e.setName(form.getName());
        e.setHost(form.getHost());
        e.setPort(form.getPort());
        e.setUsername(form.getUsername());
        e.setPassword(form.getPassword());
        e.setRemoteDir(form.getRemoteDir());
        sftpProfileRepository.save(e);
        redirectAttributes.addFlashAttribute("message", "SFTP profile added");
        return "redirect:/settings";
    }

    @PostMapping("/settings/oracle")
    public String addOracle(@Valid @ModelAttribute("oracleForm") OracleProfileRequest form,
                            BindingResult bindingResult,
                            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("org.springframework.validation.BindingResult.oracleForm", bindingResult);
            redirectAttributes.addFlashAttribute("oracleForm", form);
            return "redirect:/settings";
        }
        OracleProfileEntity e = new OracleProfileEntity();
        e.setName(form.getName());
        e.setJdbcUrl(form.getJdbcUrl());
        e.setUsername(form.getUsername());
        e.setPassword(form.getPassword());
        oracleProfileRepository.save(e);
        redirectAttributes.addFlashAttribute("message", "Oracle profile added");
        return "redirect:/settings";
    }

    @PostMapping("/settings/doctype")
    public String addDocType(@Valid @ModelAttribute("docTypeForm") DocTypeRequest form,
                             BindingResult bindingResult,
                             RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("org.springframework.validation.BindingResult.docTypeForm", bindingResult);
            redirectAttributes.addFlashAttribute("docTypeForm", form);
            return "redirect:/settings";
        }
        DocTypeMappingEntity e = new DocTypeMappingEntity();
        e.setExtension(form.getExtension().toUpperCase());
        e.setDocTypeId(form.getDocTypeId());
        docTypeMappingRepository.save(e);
        redirectAttributes.addFlashAttribute("message", "docType mapping added");
        return "redirect:/settings";
    }

    @PostMapping("/settings/fs-roots")
    public String saveFsRoots(@Valid @ModelAttribute("fsRootsForm") FsRootsRequest form,
                              BindingResult bindingResult,
                              RedirectAttributes redirectAttributes,
                              Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("sftpProfiles", sftpProfileRepository.findAll());
            model.addAttribute("oracleProfiles", oracleProfileRepository.findAll());
            model.addAttribute("docTypes", docTypeMappingRepository.findAll());
            return "settings";
        }
        allowedRootsService.setAllowedRootsText(form.getRootsText());
        redirectAttributes.addFlashAttribute("message", "File system roots updated");
        return "redirect:/settings";
    }

}
