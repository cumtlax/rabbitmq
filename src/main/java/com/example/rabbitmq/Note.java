package com.example.rabbitmq;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("note")
public class Note {
    @TableId(type = IdType.INPUT)
    public String id;
    public String title;

    public Note() {}

    public Note(String id, String title) {
        this.id = id;
        this.title = title;
    }
}
