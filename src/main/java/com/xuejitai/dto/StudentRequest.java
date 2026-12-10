package com.xuejitai.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

public class StudentRequest {
    @NotBlank @Pattern(regexp = "\\d{6,12}")
    private String no;
    @NotBlank @Size(max = 50)
    private String name;

    public String getNo() { return no; }
    public void setNo(String no) { this.no = no; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
