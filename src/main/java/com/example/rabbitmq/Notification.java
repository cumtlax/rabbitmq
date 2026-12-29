package com.example.rabbitmq;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("notification")
public class Notification {
    @TableId(type = IdType.INPUT)
    public String id;
    public String content;

    public Notification() {}

    public Notification(String id, String content) {
        this.id = id;
        this.content = content;
    }
}
