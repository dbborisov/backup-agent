package com.backupagent.web.dto;

import jakarta.validation.constraints.NotNull;

public class FsRootsRequest {

    @NotNull
    private String rootsText = "";

    public String getRootsText() {
        return rootsText;
    }

    public void setRootsText(String rootsText) {
        this.rootsText = rootsText;
    }
}
