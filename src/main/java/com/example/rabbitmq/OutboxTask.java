package com.example.rabbitmq;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("outbox_task")
public class OutboxTask {
    @TableId(type = IdType.INPUT)
    public String id;
    public String status;

    public OutboxTask() {}

    public OutboxTask(String id, String status) {
        this.id = id;
        this.status = status;
    }
}
