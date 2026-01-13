package com.backupagent.web.dto;

import com.backupagent.domain.step.StepType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public class StepPayload {
    private Long id;
    private int ord;
    private StepType type;
    private Map<String, Object> params;

        public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

public int getOrd() {
        return ord;
    }

    public void setOrd(int ord) {
        this.ord = ord;
    }

    public StepType getType() {
        return type;
    }

    public void setType(StepType type) {
        this.type = type;
    }

    public Map<String, Object> getParams() {
        return params;
    }

    public void setParams(Map<String, Object> params) {
        this.params = params;
    }
}
