package com.example.rabbitmq;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class RabbitMqDemo implements ApplicationRunner {
    @Autowired private NoteService service;
    @Autowired private OutboxTaskMapper tasks;
    @Autowired private RabbitTemplate rabbit;
    @Autowired private ApplicationArguments options;

    // 只对本次新建的笔记模拟两次故障。恢复旧任务时直接按正常路径发送。
    private final String noteId = UUID.randomUUID().toString();
    private int attempt;

    @Override
    public void run(ApplicationArguments args) {
        rabbit.setReturnsCallback(msg -> System.out.println("[退回] " + msg.getRoutingKey()
                + " " + msg.getReplyText()));
        if (args.containsOption("resume")) {
            System.out.println("仅恢复待发送任务，不创建新笔记");
            return;
        }
        service.publish(noteId, "新疆旅游攻略", args.containsOption("rollback"));
        System.out.println("[事务提交] 笔记和 PENDING 任务已保存 " + noteId);
    }

    // 每轮结束 3 秒后再扫描。发送时不占用数据库事务。
    @Scheduled(initialDelay = 3000, fixedDelay = 3000)
    public void dispatch() {
        if (options.containsOption("pause")) return;
        for (OutboxTask task : tasks.selectList(Wrappers.<OutboxTask>query().eq("status", "PENDING"))) {
            try {
                publish(task);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                System.out.println("[保留 PENDING] " + task.id + " " + ex);
            }
        }
    }

    private void publish(OutboxTask task) throws Exception {
        int round = noteId.equals(task.id) ? ++attempt : 0;
        String key = round == 1 ? "wrong.key" : RabbitMqConfig.KEY;
        CorrelationData data = new CorrelationData();
        // 每次发布有新的确认对象，重试时沿用同一个业务 ID。
        rabbit.convertAndSend(RabbitMqConfig.EXCHANGE, key, task.id, message -> {
            message.getMessageProperties().setMessageId(task.id);
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            return message;
        }, data);

        var confirm = data.getFuture().get(5, TimeUnit.SECONDS);
        if (!confirm.isAck() || data.getReturned() != null) {
            System.out.println("[保留 PENDING] 发布未确认或消息被退回 " + task.id);
            return;
        }
        if (round == 2) {
            System.out.println("[模拟中断] 已入队，未更新 SENT，下轮会重复发送 " + task.id);
            return;
        }
        tasks.updateById(new OutboxTask(task.id, "SENT"));
        System.out.println("[SENT] 发布成功 " + task.id);
    }

    @RabbitListener(queues = RabbitMqConfig.QUEUE, ackMode = "MANUAL")
    public void consume(String id, Message message, Channel channel) throws IOException {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            // Spring 代理正常返回时，通知写入事务已经提交。
            service.notifyFollower(id);
            System.out.println("[通知] 新增一条通知 " + id);
        } catch (DuplicateKeyException duplicate) {
            // 唯一写入是插入通知，主键冲突说明此前已成功，当前投递仍要 ACK。
            System.out.println("[幂等] 通知已存在，跳过重复写入 " + id);
        } catch (RuntimeException ex) {
            channel.basicReject(tag, false);
            System.out.println("[死信] 通知未生成，需排查 " + ex);
            return;
        }
        channel.basicAck(tag, false);
        System.out.println("[消费 ACK] " + id);
    }
}
