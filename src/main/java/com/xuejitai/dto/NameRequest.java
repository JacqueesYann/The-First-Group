package com.xuejitai.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

public class NameRequest {
    @NotBlank @Size(max = 80)
    private String name;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
