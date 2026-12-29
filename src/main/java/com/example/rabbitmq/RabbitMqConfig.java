package com.example.rabbitmq;

import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.HeadersExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/** 每组用两条独立的临时队列，便于对照同一次发布的不同去向。 */
@Configuration(proxyBeanMethods = false)
public class RabbitMqConfig {

    public final DirectExchange direct = new DirectExchange("demo.v19.direct");
    public final Queue feed = new AnonymousQueue();
    public final Queue notification = new AnonymousQueue();

    public final FanoutExchange fanout = new FanoutExchange("demo.v19.fanout");
    public final Queue audit = new AnonymousQueue();
    public final Queue statistics = new AnonymousQueue();

    public final TopicExchange topic = new TopicExchange("demo.v19.topic");
    public final Queue search = new AnonymousQueue();
    public final Queue history = new AnonymousQueue();

    public final HeadersExchange headers = new HeadersExchange("demo.v19.headers");
    public final Queue recommend = new AnonymousQueue();
    public final Queue candidates = new AnonymousQueue();

    @Bean
    public Declarables routes() {
        // Spring 启动连接时，RabbitAdmin 把下面的交换机、队列和绑定声明到 RabbitMQ。
        return new Declarables(
                // Direct 精确匹配。同一个键可以同时绑定两条队列。
                direct, feed, notification,
                BindingBuilder.bind(feed).to(direct).with("note.published"),
                BindingBuilder.bind(feed).to(direct).with("note.updated"),
                BindingBuilder.bind(notification).to(direct).with("note.published"),

                // Fanout 忽略路由键，每条绑定队列都收到一份。
                fanout, audit, statistics,
                BindingBuilder.bind(audit).to(fanout),
                BindingBuilder.bind(statistics).to(fanout),

                // Topic 按点号分段。* 匹配一段，# 匹配零段或多段。
                topic, search, history,
                BindingBuilder.bind(search).to(topic).with("note.*"),
                BindingBuilder.bind(history).to(topic).with("note.#"),

                // Headers 只看消息头。推荐要求两个条件同时成立，候选只需满足其一。
                headers, recommend, candidates,
                BindingBuilder.bind(recommend).to(headers)
                        .whereAll(Map.of("category", "travel", "visibility", "public")).match(),
                BindingBuilder.bind(candidates).to(headers)
                        .whereAny(Map.of("category", "travel", "visibility", "public")).match()
        );
    }
}
