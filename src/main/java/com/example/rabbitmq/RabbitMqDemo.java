package com.example.rabbitmq;

import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 给四种交换机分别发同样的四条事件，逐个读取队列，观察实际路由结果。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private RabbitMqConfig config;

    @Override
    public void run(ApplicationArguments args) {
        publishEvents(config.direct);
        show("Feed（发布或更新）", config.feed);
        show("通知（仅发布）", config.notification);

        publishEvents(config.fanout);
        show("审计（全部）", config.audit);
        show("统计（全部）", config.statistics);

        publishEvents(config.topic);
        show("搜索（note.*）", config.search);
        show("历史（note.#）", config.history);

        publishEvents(config.headers);
        show("推荐（旅行且公开）", config.recommend);
        show("候选（旅行或公开）", config.candidates);
    }

    private void publishEvents(Exchange exchange) {
        System.out.println("\n=== " + exchange.getName() + " ===");
        // 本组共用一个通道，等四次发布都被确认后再读取，避免过早得到空队列。
        rabbit.invoke(ops -> {
            send(exchange, "A 发布旅行笔记", "note.published", "travel", "public");
            send(exchange, "B 更新美食笔记", "note.updated", "food", "public");
            send(exchange, "C 私密旅行笔记审核通过", "note.review.passed", "travel", "private");
            send(exchange, "D 关注用户", "user.followed", "other", "private");
            ops.waitForConfirmsOrDie(5000);
            return null;
        });
    }

    private void send(Exchange exchange, String body, String key, String category, String visibility) {
        rabbit.convertAndSend(exchange.getName(), key, body, message -> {
            message.getMessageProperties().setHeader("category", category);
            message.getMessageProperties().setHeader("visibility", visibility);
            return message;
        });
    }

    private void show(String label, Queue queue) {
        // 直接从 RabbitMQ 逐条取出，匹配规则全部由交换机执行。
        List<Object> received = new ArrayList<>();
        Object body;
        while ((body = rabbit.receiveAndConvert(queue.getName())) != null) {
            received.add(body);
        }
        System.out.println(label + " 收到 " + received.size() + " 条 " + received);
    }
}
