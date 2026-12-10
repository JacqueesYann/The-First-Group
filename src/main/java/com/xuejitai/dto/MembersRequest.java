package com.xuejitai.dto;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

import java.util.List;

public class MembersRequest {
    @NotNull @Size(min = 1, max = 2000)
    private List<@NotBlank @Pattern(regexp = "\\d{6,12}") String> nos;

    public List<String> getNos() { return nos; }
    public void setNos(List<String> nos) { this.nos = nos; }
}
