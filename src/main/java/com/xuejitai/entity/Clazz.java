package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 班级（Class 是 Java 关键字，实体名用 Clazz） */
@TableName("t_class")
public class Clazz {
    private Long id;
    private String name;
    private String tone;
    private String ownerNo;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getTone() { return tone; }
    public void setTone(String tone) { this.tone = tone; }
    public String getOwnerNo() { return ownerNo; }
    public void setOwnerNo(String ownerNo) { this.ownerNo = ownerNo; }
}
