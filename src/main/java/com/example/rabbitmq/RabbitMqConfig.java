package com.example.rabbitmq;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {
    public static final String EXCHANGE = "demo.v20.notes";
    public static final String KEY = "note.published";
    public static final String QUEUE = "demo.v20.notify";
    public static final String DEAD = "demo.v20.dead";

    @Bean
    public Declarables routes() {
        DirectExchange exchange = new DirectExchange(EXCHANGE);
        // 拒绝且不重投时，借用默认交换机按死信队列名称路由。
        Queue queue = QueueBuilder.durable(QUEUE)
                .deadLetterExchange("").deadLetterRoutingKey(DEAD).build();
        return new Declarables(exchange, queue, QueueBuilder.durable(DEAD).build(),
                BindingBuilder.bind(queue).to(exchange).with(KEY));
    }
}
