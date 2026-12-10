package com.xuejitai.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

public class TransferRequest {
    @NotBlank @Size(max = 50)
    private String toClass;

    public String getToClass() { return toClass; }
    public void setToClass(String toClass) { this.toClass = toClass; }
}
